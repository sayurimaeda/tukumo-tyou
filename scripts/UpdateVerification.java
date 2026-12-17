import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

class UpdateVerification {
    private static final String CONTEXT = "desktop-linux";
    private static final String CONTAINER = "tukumo-stage3-verification";
    private static final String VOLUME = "01652da67e37aa5e33a228f33c9603e6e46bdb1862647c9e94ff10ba68f559c9";
    private static final String DB = "jdbc:mysql://127.0.0.1:33383/tukumo_stage3_verify";
    private static final String JAR = "tukumo-tyou-0.0.1-SNAPSHOT.jar";
    private static final Path ROOT = Path.of("").toAbsolutePath().normalize();
    private static final Path WORK = ROOT.resolve("target").resolve("verification-update");
    private static final Path STATE = WORK.resolve("java-active.properties");
    private static final Path JAVA = Path.of(System.getProperty("java.home"), "bin", "java.exe");
    private static final Pattern COUNTS = Pattern.compile(
            "^\\[(?:INFO|WARNING|ERROR)] Tests run: (\\d+), Failures: (\\d+), Errors: (\\d+), Skipped: (\\d+)(?:,.*? -- in ([\\w.]+))?\\s*$");
    private static final Pattern MAVEN_PHASE = Pattern.compile(
            "^\\[INFO] --- ([\\w.:-]+) \\([\\w.-]+\\) @ tukumo-tyou ---$");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private static final Map<String, String> ENV = new HashMap<>();
    private record LaunchDiagnostics(java.util.concurrent.CompletableFuture<String> stdout,
            java.util.concurrent.CompletableFuture<String> stderr) {}
    private static final java.util.concurrent.ConcurrentMap<Long, LaunchDiagnostics> LAUNCH_DIAGNOSTICS = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile String stage = "作業場所を確認しています";
    private static volatile boolean initialMigrationMode;
    private static final Instant RUN_STARTED = Instant.now();
    private static Thread progressThread;

    static final class MigrationGate {
        private int state;
        static boolean migrationRequired(boolean alreadyComplete) { return !alreadyComplete; }
        void backupComplete(boolean ok) { advance(0, ok, 1); }
        void restoreVerified(boolean ok) { advance(1, ok, 2); }
        void sqlPrevalidated(boolean ok) { advance(2, ok, 3); }
        void sourceIntegrityVerified(boolean ok) { advance(3, ok, 4); }
        boolean mayApplyMigration() { return state == 4; }
        void migrationApplied(boolean ok) { advance(4, ok, 5); }
        void postIntegrityVerified(boolean ok) { advance(5, ok, 6); }
        private void advance(int expected, boolean ok, int next) {
            if (state != expected || !ok) throw new IllegalStateException("FR-052 migration safety gate rejected progression.");
            state = next;
        }
    }

    record MigrationPlan(boolean adoptedFeaturesRequired, boolean trashRetentionRequired) {
        boolean required() { return adoptedFeaturesRequired || trashRetentionRequired; }
    }

    record AdoptedSchemaState(String database, int present, int expected, int incompatible) {
        boolean complete() { return present == expected; }
        boolean consistent() { return incompatible == 0; }
    }

    static MigrationPlan migrationPlan(AdoptedSchemaState adopted, TrashSchemaState trash) throws SafeFailure {
        require("tukumo_stage3_verify".equals(adopted.database()),
                "Selected verification database identity could not be confirmed.");
        require(adopted.consistent() && trash.compatible(),
                "Existing schema is partially incompatible; no migration was attempted.");
        require(!trash.migrationRecorded() || trash.complete(),
                "FR-052 migration marker and schema disagree; no migration was attempted.");
        return new MigrationPlan(!adopted.complete(), !trash.complete());
    }

    public static void main(String[] args) {
        initialMigrationMode = Arrays.asList(args).contains("--initial-migration");
        progressThread = Thread.ofVirtual().start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try { Thread.sleep(10000); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
                System.out.printf("進行中：%s（経過 %s）%n", stage, Duration.between(RUN_STARTED, Instant.now()).toSeconds() + "秒");
            }
        });
        try {
            boolean recoveryMode = Arrays.asList(args).contains("--restore-backup-to-isolated");
            require(recoveryMode ? args.length == 2
                    : args.length == 0 || args.length == 1 && args[0].equals("--initial-migration"),
                    "Unexpected task arguments.");
            Files.createDirectories(WORK);
            try (var channel = java.nio.channels.FileChannel.open(WORK.resolve("update.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE); var lock = channel.tryLock()) {
                require(lock != null, "An update is already running.");
                if (recoveryMode)
                    restoreBackupToIsolated(args[1]);
                else update();
            }
        } catch (Exception e) {
            System.err.println("停止工程「" + stage + "」：" + safeMessage(e));
            System.exit(1);
        } finally {
            progressThread.interrupt();
        }
    }

    private static void update() throws Exception {
        require(Runtime.version().feature() == 21, "This task requires the existing Java 21 runtime.");
        stage = "Docker EngineとContextを確認しています";
        System.out.println("[1/13] " + stage);
        require(blankEnv("DOCKER_HOST") && (blankEnv("DOCKER_CONTEXT")
                || CONTEXT.equals(System.getenv("DOCKER_CONTEXT"))), "Unexpected Docker endpoint override.");
        require(CONTEXT.equals(capture(List.of("docker", "context", "show"), null)), "Select desktop-linux in the user terminal.");
        require("npipe:////./pipe/dockerDesktopLinuxEngine".equals(
                docker("context", "inspect", CONTEXT, "--format", "{{.Endpoints.docker.Host}}")),
                "desktop-linux is not the local Docker Desktop Linux Engine.");
        try {
            require(!docker("info", "--format", "{{.ServerVersion}}").isEmpty(), "Docker Engine did not return a version.");
        } catch (IOException e) {
            throw new SafeFailure("Cannot reach the local Docker Engine from this VS Code session.");
        }

        stage = "既存の検証コンテナ・ボリュームを照合しています";
        System.out.println("[2/13] " + stage);
        stage = "検証コンテナのvolumeを確認しています";
        var mounts = inspect("{{range .Mounts}}{{println .Destination .Type .Name}}{{end}}").lines()
                .filter(line -> line.startsWith("/var/lib/mysql ")).toList();
        stage = "記録済み検証volumeとの一致を確認しています";
        require(mounts.equals(List.of("/var/lib/mysql volume " + VOLUME)), "The verification data volume does not match.");
        System.out.println("Existing verification DB volume identity: verified.");
        stage = "公開ポートが検証用loopbackのみか確認しています";
        String bindings = inspect(
                "{{range $port, $bindings := .HostConfig.PortBindings}}{{range $bindings}}{{println $port .HostIp .HostPort}}{{end}}{{end}}");
        stage = "検証用ポートとの一致を確認しています";
        require("3306/tcp 127.0.0.1 33383".equals(bindings),
                "Expected only the loopback binding 127.0.0.1:33383.");
        stage = "既存検証コンテナの状態を確認しています";
        String status = inspect("{{.State.Status}}");
        if (Set.of("created", "exited").contains(status)) {
            stage = "既存の検証コンテナを起動しています";
            docker("start", CONTAINER);
        }
        else require("running".equals(status), "The verification container is neither stopped nor running.");

        stage = "検証DBの認証と接続先を確認しています";
        System.out.println("[3/13] " + stage);
        var entries = inspect("{{range .Config.Env}}{{println .}}{{end}}END").lines()
                .filter(value -> value.startsWith("MYSQL_ROOT_PASSWORD=")).toList();
        require(entries.size() == 1 && entries.getFirst().length() > "MYSQL_ROOT_PASSWORD=".length(),
                "Registered verification credential missing.");
        ENV.put("MYSQL_ROOT_PASSWORD", entries.getFirst().substring("MYSQL_ROOT_PASSWORD=".length()));
        ENV.put("SPRING_DATASOURCE_PASSWORD", ENV.get("MYSQL_ROOT_PASSWORD"));
        ENV.put("SPRING_DATASOURCE_USERNAME", "root");
        ENV.put("SPRING_DATASOURCE_URL", DB);
        ENV.put("APP_TRASH_RETENTION_ENABLED", "false");
        ENV.put("SPRING_AI_MCP_SERVER_ENABLED", "false");
        ENV.put("SERVER_ADDRESS", "127.0.0.1");
        ENV.put("SERVER_PORT", "8083");
        awaitDatabase();

        stage = "正式採用機能とFR-052の移行状況を確認しています";
        System.out.println("[4/13] " + stage);
        AdoptedSchemaState adopted = inspectAdoptedFeatureMigration(CONTAINER);
        TrashSchemaState schema = inspectTrashRetentionMigration();
        MigrationPlan plan = migrationPlan(adopted, schema);
        System.out.printf("Migration status: adopted=%s (%d/%d checks), FR-052=%s%n",
                adopted.complete() ? "complete" : "required", adopted.present(), adopted.expected(),
                schema.complete() ? "complete" : "required");
        if (plan.required()) {
            require(initialMigrationMode,
                    "An adopted-feature or FR-052 schema migration is required. Run the explicit initial-migration task after reviewing its backup requirements.");
            migrateSchemasWithBackup(plan);
        } else {
            System.out.println("Both schemas are complete; duplicate migration skipped.");
            System.out.println("[5-9/13] 正式採用機能とFR-052の移行済み状態を確認したため、重複移行しません。");
            verifyRetentionRows(CONTAINER);
            verifyForeignKeyIntegrity(CONTAINER, "既存スキーマ確認後");
        }

        stage = "[10/13] 最新ソースの全件テストを実行しています";
        System.out.println(stage);
        Path run = WORK.resolve(UUID.randomUUID().toString().replace("-", ""));
        String sourceFingerprint = testSourceFingerprint();
        writeRunManifest(run, sourceFingerprint);
        System.out.println("Verification run ID: " + run.getFileName());
        System.out.println("Isolated Maven output: " + ROOT.relativize(run));
        System.out.println("Test source fingerprint (SHA-256): " + sourceFingerprint);
        Path jar = build(run);

        stage = "[12/13] 8083番の所有者と安全な切替条件を確認しています";
        System.out.println(stage);
        Managed old = managedListener();
        Process replacement = null;
        boolean oldStopped = false;
        try {
            if (old != null) {
                oldStopped = old.process().destroyForcibly();
                require(oldStopped, "The old app could not be stopped.");
                old.process().onExit().get(10, java.util.concurrent.TimeUnit.SECONDS);
            }
            require(listeners().isEmpty(), "Another process is using 8083.");
            stage = "[13/13] 最新版を起動してHTTP応答を確認しています";
            System.out.println("[12-13/13] " + stage);
            replacement = launch(jar);
            confirm(replacement, jar);
            System.out.println("Ready: http://127.0.0.1:8083/login (PID " + replacement.pid() + ")");
        } catch (Exception failure) {
            if (replacement != null) stopChild(replacement);
            if (oldStopped) {
                Process restored = null;
                try {
                    require(listeners().isEmpty(), "8083 is occupied.");
                    restored = launch(old.jar());
                    confirm(restored, old.jar());
                    System.out.println("Previous version restored (PID " + restored.pid() + ").");
                } catch (Exception rollback) {
                    if (restored != null) stopChild(restored);
                    System.err.println("Previous version could not be restored. Its JAR and launch record are retained.");
                }
            }
            throw failure;
        }
    }

    private static Path build(Path run) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var pom = factory.newDocumentBuilder().parse(ROOT.resolve("pom.xml").toFile());
        var build = pom.getElementsByTagNameNS(pom.getDocumentElement().getNamespaceURI(), "build").item(0);
        require(build != null, "Unexpected POM layout.");
        for (var child = build.getFirstChild(); child != null; child = child.getNextSibling()) {
            require(!"directory".equals(child.getLocalName()), "POM already specifies a build directory.");
        }
        var directory = pom.createElementNS(pom.getDocumentElement().getNamespaceURI(), "directory");
        directory.setTextContent(run.toString());
        build.insertBefore(directory, build.getFirstChild());
        Path temporary = Files.createTempFile(ROOT, "verification-build-", ".xml");
        try {
            TransformerFactory.newInstance().newTransformer().transform(new DOMSource(pom), new StreamResult(temporary.toFile()));
            var command = List.of("cmd.exe", "/d", "/c", "call", cachedMaven().toString(),
                    "-B", "-f", temporary.getFileName().toString(),
                    "-DskipTests=false", "-Dmaven.test.skip=false", "-Dsurefire.useFile=false",
                    "package");
            Process process = builder(command).redirectErrorStream(true).start();
            var output = new java.util.concurrent.FutureTask<>(() -> readMavenOutput(process, run));
            Thread.startVirtualThread(output);
            try {
                if (!process.waitFor(30, java.util.concurrent.TimeUnit.MINUTES)) {
                    throw new SafeFailure("Maven timed out after 30 minutes; no exit code available.");
                }
                int exit = process.exitValue();
                System.out.println("Maven exit code: " + exit);
                MavenResult result = output.get(5, java.util.concurrent.TimeUnit.SECONDS);
                if ((result.failures() + result.errors()) > 0) {
                    for (FailureDetail failure : result.failedTests())
                        System.out.println("失敗: " + failure.test() + " / " + failure.reason() + " / " + failure.source());
                    try {
                        writeSafeDiagnostics(run, result);
                    } catch (Exception diagnosticFailure) {
                        System.err.println("安全な失敗要約の保存に失敗しました。生ログは表示していません。");
                    } finally {
                        try { removeRawSurefireDetails(run); }
                        catch (IOException ignored) { System.err.println("一部の一時Surefire詳細を削除できませんでした。"); }
                    }
                }
                if ((result.failures() + result.errors()) > result.failedTests().size())
                    System.out.println("失敗詳細の一部はSurefire XMLから取得できず、安全な保存要約にも含まれていません。");
                Path jar = run.resolve(JAR);
                require(exit == 0 && result.success() && result.allTestsPassed() && Files.isRegularFile(jar),
                        "Maven phase: " + result.phase() + "; " + result.diagnosis(exit, Files.isRegularFile(jar)));
                System.out.println("BUILD SUCCESS");
                return jar;
            } finally {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                if (process.isAlive()) process.destroyForcibly();
                output.cancel(true);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String testSourceFingerprint() throws Exception {
        Path sourceRoot = ROOT.resolve("src/test/java");
        var files = new ArrayList<Path>();
        try (var stream = Files.walk(sourceRoot)) {
            stream.filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".java"))
                    .forEach(files::add);
        }
        files.sort(Comparator.comparing(path -> sourceRoot.relativize(path).toString()));
        var digest = java.security.MessageDigest.getInstance("SHA-256");
        for (Path file : files) {
            digest.update(sourceRoot.relativize(file).toString().replace('\\', '/').getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            digest.update(Files.readAllBytes(file));
            digest.update((byte) 0xff);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void writeRunManifest(Path run, String sourceFingerprint) throws Exception {
        Files.createDirectories(run);
        var values = new Properties();
        values.setProperty("runId", run.getFileName().toString());
        values.setProperty("workflow", initialMigrationMode ? "initial-migration" : "regular-update");
        values.setProperty("startedAtJst", OffsetDateTime.now(ZoneId.of("Asia/Tokyo")).toString());
        values.setProperty("testSourceFingerprintSha256", sourceFingerprint);
        Path manifest = run.resolve("execution.properties");
        try (var writer = Files.newBufferedWriter(manifest, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            values.store(writer, "Safe verification run identity; source content is represented by SHA-256 only");
        }
    }

    private record FailureDetail(String test, String reason, String source) {}

    private record MavenResult(String phase, boolean success, int tests, int failures, int errors, int skipped,
            List<FailureDetail> failedTests) {
        boolean allTestsPassed() { return tests > 0 && failures == 0 && errors == 0 && skipped == 0; }

        String diagnosis(int exit, boolean jarExists) {
            if (failures > 0 || errors > 0 || skipped > 0)
                return "tests=" + tests + ", failures=" + failures + ", errors=" + errors + ", skipped=" + skipped;
            if (exit != 0) return "Maven did not complete successfully.";
            if (!success || !allTestsPassed()) return "Missing BUILD SUCCESS or full-test totals.";
            return jarExists ? "Unexpected result." : "The isolated output is missing the expected JAR.";
        }
    }

    private static MavenResult readMavenOutput(Process process, Path run) throws IOException {
        String phase = "Maven startup";
        boolean success = false;
        int tests = -1, failures = 0, errors = 0, skipped = 0;
        try (var reader = process.inputReader()) {
            for (String line; (line = reader.readLine()) != null;) {
                line = line.replaceAll("\\x1B\\[[0-9;]*m", "").stripTrailing();
                var goal = MAVEN_PHASE.matcher(line);
                if (goal.matches()) {
                    phase = goal.group(1);
                    System.out.println("Maven phase: " + phase);
                    if (phase.contains("package")) stage = "[11/13] 最終packageを実行しています";
                }
                var counts = COUNTS.matcher(line);
                if (counts.matches()) {
                    if (counts.group(5) == null) {
                        tests = Integer.parseInt(counts.group(1));
                        failures = Integer.parseInt(counts.group(2));
                        errors = Integer.parseInt(counts.group(3));
                        skipped = Integer.parseInt(counts.group(4));
                        System.out.printf("Tests run: %d, Failures: %d, Errors: %d, Skipped: %d%n",
                                tests, failures, errors, skipped);
                    } else if (!"0".equals(counts.group(2)) || !"0".equals(counts.group(3))) {
                        System.out.printf("Test class: %s; tests=%s, failures=%s, errors=%s, skipped=%s%n",
                                counts.group(5), counts.group(1), counts.group(2), counts.group(3), counts.group(4));
                    }
                }
                if ("[INFO] BUILD SUCCESS".equals(line)) success = true;
            }
        }
        return new MavenResult(phase, success, tests, failures, errors, skipped,
                readFailedTests(run));
    }

    private static List<FailureDetail> readFailedTests(Path buildDirectory) throws IOException {
        Path reports = buildDirectory.resolve("surefire-reports");
        if (!Files.isDirectory(reports)) return List.of();
        var failed = new TreeMap<String, FailureDetail>();
        var factory = DocumentBuilderFactory.newInstance();
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            try (var files = Files.list(reports)) {
                for (Path report : files.filter(path -> path.getFileName().toString().startsWith("TEST-")
                        && path.getFileName().toString().endsWith(".xml")).toList()) {
                    var document = factory.newDocumentBuilder().parse(report.toFile());
                    var cases = document.getElementsByTagName("testcase");
                    for (int i = 0; i < cases.getLength(); i++) {
                        var testCase = (org.w3c.dom.Element) cases.item(i);
                        for (var child = testCase.getFirstChild(); child != null; child = child.getNextSibling()) {
                            if (child instanceof org.w3c.dom.Element result
                                    && ("failure".equals(result.getTagName()) || "error".equals(result.getTagName()))) {
                                String className = testCase.getAttribute("classname");
                                if (!className.matches("[A-Za-z0-9_.$]+")) className = "unknown-test-class";
                                String methodName = testCase.getAttribute("name").split("[\\[(]", 2)[0].strip();
                                if (!methodName.matches("[A-Za-z_$][A-Za-z0-9_$]*")) methodName = "method-name-unavailable";
                                String test = className + "#" + methodName;
                                String type = result.getAttribute("type");
                                String simpleType = type.substring(type.lastIndexOf('.') + 1);
                                if (!simpleType.matches("[A-Za-z0-9_$]*")) simpleType = "unknown";
                                String reason = "failure".equals(result.getTagName())
                                        ? "期待値と実際の結果が不一致（値の詳細は省略）"
                                        : "例外 " + (simpleType.isBlank() ? "詳細不明" : simpleType);
                                var frame = Pattern.compile("at com\\.example\\.tukumo_tyou\\.[\\w$]+\\.[\\w$]+\\([^()]+?\\.java:(\\d+)\\)")
                                        .matcher(result.getTextContent());
                                String source = "source location unavailable";
                                if (frame.find()) {
                                    String file = sourceFile(result.getTextContent(), frame.start());
                                    String base = file.endsWith("Test.java") ? "src/test/java/com/example/tukumo_tyou/"
                                            : "src/main/java/com/example/tukumo_tyou/";
                                    source = base + file + ":" + frame.group(1);
                                }
                                failed.put(test, new FailureDetail(test, reason, source));
                            }
                        }
                    }
                }
            }
        } catch (javax.xml.parsers.ParserConfigurationException | org.xml.sax.SAXException e) {
            throw new IOException("Could not read isolated Surefire failure details.", e);
        }
        return List.copyOf(failed.values());
    }

    private static String sourceFile(String stack, int from) {
        var frame = Pattern.compile("at com\\.example\\.tukumo_tyou\\.[\\w$]+\\.[\\w$]+\\(([^():]+\\.java):\\d+\\)").matcher(stack);
        return frame.find(from) ? frame.group(1) : "unknown.java";
    }

    private static void writeSafeDiagnostics(Path run, MavenResult result) throws Exception {
        Path directory = WORK.resolve("diagnostics");
        Files.createDirectories(directory);
        Path ignoredTarget = ROOT.resolve("target").toRealPath();
        require(directory.toRealPath().startsWith(ignoredTarget) && directory.normalize().startsWith(WORK)
                && directory.normalize().startsWith(ROOT.resolve("target")),
                "Diagnostic folder must remain under ignored target output.");
        var values = new Properties();
        values.setProperty("runId", run.getFileName().toString());
        values.setProperty("executedAtJst", OffsetDateTime.now(ZoneId.of("Asia/Tokyo")).toString());
        values.setProperty("tests", Integer.toString(result.tests()));
        values.setProperty("failures", Integer.toString(result.failures()));
        values.setProperty("errors", Integer.toString(result.errors()));
        values.setProperty("skipped", Integer.toString(result.skipped()));
        values.setProperty("failureCount", Integer.toString(result.failedTests().size()));
        for (int i = 0; i < result.failedTests().size(); i++) {
            FailureDetail item = result.failedTests().get(i);
            values.setProperty("failure." + i + ".test", item.test());
            values.setProperty("failure." + i + ".reason", item.reason());
            values.setProperty("failure." + i + ".expectedActual", "個人情報保護のため値は記録しない");
            values.setProperty("failure." + i + ".source", item.source());
        }
        try (var writer = Files.newBufferedWriter(directory.resolve(run.getFileName() + ".properties"), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            values.store(writer, "Safe Surefire summary; raw input and messages intentionally omitted");
        }
    }

    private static void removeRawSurefireDetails(Path run) throws IOException {
        Path reports = run.resolve("surefire-reports");
        if (!Files.isDirectory(reports)) return;
        try (var files = Files.list(reports)) {
            for (Path file : files.filter(path -> path.getFileName().toString().startsWith("TEST-")
                    || path.getFileName().toString().endsWith(".txt")).toList()) Files.deleteIfExists(file);
        }
    }

    private static Path cachedMaven() throws Exception {
        var wrapper = new Properties();
        try (var reader = Files.newBufferedReader(ROOT.resolve(".mvn/wrapper/maven-wrapper.properties"))) {
            wrapper.load(reader);
        }
        String url = wrapper.getProperty("distributionUrl", "");
        String archive = url.substring(url.lastIndexOf('/') + 1);
        require(archive.matches("apache-maven-[0-9.]+-bin\\.zip"), "Unexpected Maven Wrapper distribution.");
        String distribution = archive.substring(0, archive.length() - "-bin.zip".length());
        String hash = HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(url.getBytes(StandardCharsets.UTF_8)));
        String override = System.getenv("MAVEN_USER_HOME");
        Path cache = override == null || override.isBlank()
                ? Path.of(System.getenv("USERPROFILE"), ".m2") : Path.of(override);
        Path executable = cache.resolve("wrapper/dists").resolve(distribution).resolve(hash).resolve("bin/mvn.cmd");
        require(Files.isRegularFile(executable), "The configured Maven distribution is not in the user's existing Wrapper cache.");
        return executable;
    }

    private static void awaitDatabase() throws Exception {
        Instant deadline = Instant.now().plusSeconds(40);
        SafeFailure last = new SafeFailure("TCP 127.0.0.1:33383 did not accept a connection.");
        do {
            stage = "検証DBの33383番接続を確認しています";
            try (var socket = new Socket()) {
                socket.connect(new InetSocketAddress("127.0.0.1", 33383), 1000);
            } catch (IOException failure) {
                last = new SafeFailure(failure instanceof SocketTimeoutException
                        ? "TCP connection timed out." : "TCP connection failed or was refused.");
                Thread.sleep(1000);
                continue;
            }
            stage = "検証DBの認証とSELECT 1を確認しています";
            try {
                require("1".equals(mysqlQuery(CONTAINER, "SELECT 1", "verification DB authentication SELECT 1")),
                        "docker.exe exited 0, but MySQL stdout did not match the expected SELECT 1 result.");
                return;
            } catch (SafeFailure failure) {
                last = failure;
            }
            Thread.sleep(1000);
        } while (Instant.now().isBefore(deadline));
        throw new SafeFailure("Readiness deadline exceeded. Last attempt: " + last.getMessage());
    }

    static record TrashSchemaState(boolean column, boolean index, boolean historyTable,
            boolean migrationRecorded, boolean compatible) {
        boolean complete() { return column && index && historyTable && migrationRecorded; }
    }

    private static String metadataTable(String table) {
        return "EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_type='BASE TABLE' AND table_name='" + table + "')";
    }

    private static String metadataColumn(String table, String column) {
        return "EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='" + table + "' AND column_name='" + column + "')";
    }

    private static String metadataColumnType(String table, String column, String dataType) {
        return "EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='" + table + "' AND column_name='" + column + "' AND data_type='" + dataType + "')";
    }

    private static String metadataColumnNullability(String table, String column, String nullable) {
        return "EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='" + table + "' AND column_name='" + column + "' AND is_nullable='" + nullable + "')";
    }

    private static String metadataForeignKey(String table, String column, String referencedTable, String referencedColumn) {
        return "EXISTS(SELECT 1 FROM information_schema.key_column_usage WHERE constraint_schema=DATABASE() AND table_name='" + table + "' AND column_name='" + column + "' AND referenced_table_name='" + referencedTable + "' AND referenced_column_name='" + referencedColumn + "')";
    }

    private static String metadataForeignKeyRule(String table, String column, String referencedTable,
            String referencedColumn, String deleteRule) {
        return "EXISTS(SELECT 1 FROM information_schema.key_column_usage k JOIN information_schema.referential_constraints r "
                + "ON r.constraint_schema=k.constraint_schema AND r.table_name=k.table_name AND r.constraint_name=k.constraint_name "
                + "WHERE k.constraint_schema=DATABASE() AND k.table_name='" + table + "' AND k.column_name='" + column
                + "' AND k.referenced_table_name='" + referencedTable + "' AND k.referenced_column_name='" + referencedColumn
                + "' AND r.delete_rule='" + deleteRule + "')";
    }

    private static String metadataIndex(String table, String index, String columns) {
        return "EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='" + table
                + "' AND index_name='" + index + "' AND non_unique=0 GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='" + columns + "')";
    }

    static List<String> adoptedSchemaChecks() {
        var checks = new ArrayList<String>();
        for (String table : List.of("user_genres", "template_suggestion_state", "todo_repeat_rule",
                "todo_repeat_occurrence", "workday_override", "construction_workspace")) checks.add(metadataTable(table));
        Map<String, List<String>> columns = new LinkedHashMap<>();
        columns.put("user_genres", List.of("genre_id", "owner_id", "name", "color"));
        columns.put("template_suggestion_state", List.of("owner_id", "name_hash", "registrations", "muted", "offered_todo_id"));
        columns.put("todos", List.of("genre_id", "work_end", "starts_at", "ends_at"));
        columns.put("todo_templates", List.of("genre_id", "detail_memo", "standard_days", "day_method"));
        columns.put("todo_repeat_rule", List.of("rule_id", "owner_id", "task_name", "detail_memo", "rule_mode",
                "weekday_mask", "month_day", "start_date", "end_date", "respect_work", "missing_day", "active", "rule_version"));
        columns.put("todo_repeat_occurrence", List.of("rule_id", "occurrence_date", "todo_id"));
        columns.put("workday_override", List.of("owner_id", "work_date", "working"));
        columns.put("construction_workspace", List.of("owner_id", "document_json", "revision"));
        columns.forEach((table, names) -> names.forEach(column -> checks.add(metadataColumn(table, column))));
        checks.add("EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='todos' AND index_name='idx_todos_owner_schedule' GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)= 'owner_id,deleted_at,starts_at,ends_at')");
        checks.add("EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='user_genres' AND index_name='genre_name' AND non_unique=0 GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='owner_id,name')");
        checks.add("EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='template_suggestion_state' AND index_name='PRIMARY' AND non_unique=0 GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='owner_id,name_hash')");
        checks.add("EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='template_suggestion_state' AND index_name='uq_suggestion_todo' AND non_unique=0 AND column_name='offered_todo_id')");
        checks.add("EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='todo_repeat_occurrence' AND index_name='PRIMARY' AND non_unique=0 GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='rule_id,occurrence_date')");
        checks.add("EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='workday_override' AND index_name='PRIMARY' AND non_unique=0 GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='owner_id,work_date')");
        checks.add("EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='construction_workspace' AND index_name='PRIMARY' AND non_unique=0 AND column_name='owner_id')");
        for (String[] field : List.of(new String[]{"user_genres", "color"}, new String[]{"todos", "genre_id"},
                new String[]{"todos", "work_end"}, new String[]{"todos", "starts_at"}, new String[]{"todos", "ends_at"},
                new String[]{"todo_templates", "genre_id"}, new String[]{"todo_templates", "detail_memo"},
                new String[]{"todo_templates", "standard_days"}, new String[]{"todo_templates", "day_method"},
                new String[]{"todo_repeat_rule", "end_date"}, new String[]{"todo_repeat_occurrence", "todo_id"},
                new String[]{"template_suggestion_state", "offered_todo_id"}))
            checks.add(metadataColumnNullability(field[0], field[1], "YES"));
        checks.add(metadataForeignKey("todos", "genre_id", "user_genres", "genre_id"));
        checks.add(metadataForeignKey("todo_templates", "genre_id", "user_genres", "genre_id"));
        checks.add(metadataForeignKey("user_genres", "owner_id", "app_users", "user_id"));
        checks.add(metadataForeignKey("template_suggestion_state", "owner_id", "app_users", "user_id"));
        checks.add(metadataForeignKey("template_suggestion_state", "offered_todo_id", "todos", "todo_id"));
        checks.add(metadataForeignKey("todo_repeat_rule", "owner_id", "app_users", "user_id"));
        checks.add(metadataForeignKey("todo_repeat_occurrence", "rule_id", "todo_repeat_rule", "rule_id"));
        checks.add(metadataForeignKey("todo_repeat_occurrence", "todo_id", "todos", "todo_id"));
        checks.add(metadataForeignKey("workday_override", "owner_id", "app_users", "user_id"));
        checks.add(metadataForeignKey("construction_workspace", "owner_id", "app_users", "user_id"));
        return List.copyOf(checks);
    }

    static List<String> adoptedSchemaIncompatibilities() {
        var bad = new ArrayList<String>();
        Map<String, List<String>> mandatory = Map.of(
                "user_genres", List.of("genre_id", "owner_id", "name", "color"),
                "template_suggestion_state", List.of("owner_id", "name_hash", "registrations", "muted", "offered_todo_id"),
                "todo_repeat_rule", List.of("rule_id", "owner_id", "task_name", "detail_memo", "rule_mode", "weekday_mask", "month_day", "start_date", "end_date", "active"),
                "todo_repeat_occurrence", List.of("rule_id", "occurrence_date", "todo_id"),
                "workday_override", List.of("owner_id", "work_date", "working"),
                "construction_workspace", List.of("owner_id", "document_json", "revision"));
        mandatory.forEach((table, names) -> bad.add("(" + metadataTable(table) + " AND NOT ("
                + names.stream().map(column -> metadataColumn(table, column)).collect(java.util.stream.Collectors.joining(" AND ")) + "))"));
        bad.add("(" + metadataTable("app_users") + " AND NOT (" + metadataColumn("app_users", "user_id") + " AND " + metadataColumn("app_users", "username") + "))");
        bad.add("NOT " + metadataTable("app_users"));
        bad.add("(" + metadataTable("todos") + " AND NOT (" + metadataColumn("todos", "todo_id") + " AND " + metadataColumn("todos", "owner_id") + "))");
        bad.add("NOT " + metadataTable("todos"));
        bad.add("(" + metadataTable("todo_templates") + " AND NOT (" + metadataColumn("todo_templates", "template_id") + " AND " + metadataColumn("todo_templates", "owner_id") + "))");
        bad.add("NOT " + metadataTable("todo_templates"));
        for (String[] field : List.of(new String[]{"todos", "genre_id", "char"}, new String[]{"todos", "work_end", "date"},
                new String[]{"todos", "starts_at", "datetime"}, new String[]{"todos", "ends_at", "datetime"},
                new String[]{"todo_templates", "genre_id", "char"}, new String[]{"todo_templates", "standard_days", "int"},
                new String[]{"todo_templates", "day_method", "varchar"}, new String[]{"todo_repeat_rule", "start_date", "date"},
                new String[]{"todo_repeat_rule", "end_date", "date"}, new String[]{"todo_repeat_rule", "rule_version", "bigint"},
                new String[]{"todo_repeat_rule", "respect_work", "tinyint"}, new String[]{"todo_repeat_rule", "missing_day", "varchar"},
                new String[]{"workday_override", "work_date", "date"}, new String[]{"workday_override", "working", "tinyint"},
                new String[]{"construction_workspace", "document_json", "json"}, new String[]{"construction_workspace", "revision", "bigint"})) {
            bad.add("(" + metadataTable(field[0]) + " AND " + metadataColumn(field[0], field[1]) + " AND NOT (" + metadataColumnType(field[0], field[1], field[2]) + "))");
        }
        for (String[] field : List.of(new String[]{"user_genres", "genre_id", "char"}, new String[]{"user_genres", "owner_id", "bigint"},
                new String[]{"user_genres", "name", "varchar"}, new String[]{"user_genres", "color", "char"},
                new String[]{"template_suggestion_state", "owner_id", "bigint"}, new String[]{"template_suggestion_state", "name_hash", "binary"},
                new String[]{"template_suggestion_state", "registrations", "bigint"}, new String[]{"template_suggestion_state", "muted", "tinyint"},
                new String[]{"template_suggestion_state", "offered_todo_id", "bigint"},
                new String[]{"todo_repeat_rule", "rule_id", "bigint"}, new String[]{"todo_repeat_rule", "owner_id", "bigint"},
                new String[]{"todo_repeat_rule", "task_name", "varchar"}, new String[]{"todo_repeat_rule", "detail_memo", "varchar"},
                new String[]{"todo_repeat_rule", "rule_mode", "varchar"}, new String[]{"todo_repeat_rule", "weekday_mask", "int"},
                new String[]{"todo_repeat_rule", "month_day", "int"}, new String[]{"todo_repeat_rule", "active", "tinyint"},
                new String[]{"todo_repeat_occurrence", "rule_id", "bigint"}, new String[]{"todo_repeat_occurrence", "occurrence_date", "date"},
                new String[]{"todo_repeat_occurrence", "todo_id", "bigint"}, new String[]{"workday_override", "owner_id", "bigint"},
                new String[]{"construction_workspace", "owner_id", "bigint"})) {
            bad.add("(" + metadataTable(field[0]) + " AND " + metadataColumn(field[0], field[1]) + " AND NOT (" + metadataColumnType(field[0], field[1], field[2]) + "))");
        }
        bad.add("(" + metadataColumn("todos", "genre_id") + " AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todos' AND column_name='genre_id' AND data_type='char' AND character_maximum_length=36))");
        bad.add("(" + metadataColumn("todo_templates", "genre_id") + " AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_templates' AND column_name='genre_id' AND data_type='char' AND character_maximum_length=36))");
        bad.add("(" + metadataColumn("todo_templates", "detail_memo") + " AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_templates' AND column_name='detail_memo' AND data_type IN ('text','varchar')))");
        bad.add("(" + metadataColumn("todo_repeat_rule", "missing_day") + " AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_repeat_rule' AND column_name='missing_day' AND data_type='varchar' AND character_maximum_length>=8))");
        for (String[] field : List.of(new String[]{"user_genres", "color"}, new String[]{"todos", "genre_id"},
                new String[]{"todos", "work_end"}, new String[]{"todos", "starts_at"}, new String[]{"todos", "ends_at"},
                new String[]{"todo_templates", "genre_id"}, new String[]{"todo_templates", "detail_memo"},
                new String[]{"todo_templates", "standard_days"}, new String[]{"todo_templates", "day_method"},
                new String[]{"todo_repeat_occurrence", "todo_id"}, new String[]{"template_suggestion_state", "offered_todo_id"}))
            bad.add("(" + metadataColumn(field[0], field[1]) + " AND NOT " + metadataColumnNullability(field[0], field[1], "YES") + ")");
        for (String[] field : List.of(new String[]{"user_genres", "owner_id"}, new String[]{"template_suggestion_state", "owner_id"},
                new String[]{"template_suggestion_state", "offered_todo_id"}, new String[]{"todo_repeat_rule", "rule_id"},
                new String[]{"todo_repeat_rule", "owner_id"}, new String[]{"todo_repeat_occurrence", "rule_id"},
                new String[]{"todo_repeat_occurrence", "todo_id"}, new String[]{"workday_override", "owner_id"},
                new String[]{"construction_workspace", "owner_id"})) {
            bad.add("(" + metadataColumn(field[0], field[1]) + " AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='" + field[0] + "' AND column_name='" + field[1] + "' AND column_type LIKE '%unsigned%'))");
        }
        bad.add("(" + metadataTable("user_genres") + " AND NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='user_genres' AND index_name='genre_name' AND non_unique=0 GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='owner_id,name'))");
        bad.add("(" + metadataTable("template_suggestion_state") + " AND NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='template_suggestion_state' AND index_name='PRIMARY' AND non_unique=0 GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='owner_id,name_hash'))");
        bad.add("(" + metadataTable("template_suggestion_state") + " AND NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='template_suggestion_state' AND index_name='uq_suggestion_todo' AND non_unique=0 AND column_name='offered_todo_id'))");
        bad.add("(" + metadataTable("todo_repeat_occurrence") + " AND NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='todo_repeat_occurrence' AND index_name='PRIMARY' AND non_unique=0 GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='rule_id,occurrence_date'))");
        bad.add("(" + metadataTable("workday_override") + " AND NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='workday_override' AND index_name='PRIMARY' AND non_unique=0 GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='owner_id,work_date'))");
        bad.add("(" + metadataTable("construction_workspace") + " AND NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='construction_workspace' AND index_name='PRIMARY' AND non_unique=0 AND column_name='owner_id'))");
        for (String[] fk : List.of(new String[]{"todos", "genre_id", "user_genres", "genre_id", "SET NULL"},
                new String[]{"todo_templates", "genre_id", "user_genres", "genre_id", "SET NULL"},
                new String[]{"user_genres", "owner_id", "app_users", "user_id", "CASCADE"},
                new String[]{"template_suggestion_state", "owner_id", "app_users", "user_id", "CASCADE"},
                new String[]{"template_suggestion_state", "offered_todo_id", "todos", "todo_id", "SET NULL"},
                new String[]{"todo_repeat_rule", "owner_id", "app_users", "user_id", "CASCADE"},
                new String[]{"todo_repeat_occurrence", "rule_id", "todo_repeat_rule", "rule_id", "CASCADE"},
                new String[]{"todo_repeat_occurrence", "todo_id", "todos", "todo_id", "SET NULL"},
                new String[]{"workday_override", "owner_id", "app_users", "user_id", "CASCADE"},
                new String[]{"construction_workspace", "owner_id", "app_users", "user_id", "CASCADE"})) {
            bad.add("(" + metadataTable(fk[0]) + " AND " + metadataForeignKey(fk[0], fk[1], fk[2], fk[3])
                    + " AND NOT " + metadataForeignKeyRule(fk[0], fk[1], fk[2], fk[3], fk[4]) + ")");
            if (!Set.of("todos", "todo_templates").contains(fk[0]))
                bad.add("(" + metadataTable(fk[0]) + " AND NOT " + metadataForeignKey(fk[0], fk[1], fk[2], fk[3]) + ")");
        }
        return List.copyOf(bad);
    }

    private static AdoptedSchemaState inspectAdoptedFeatureMigration(String container) throws Exception {
        stage = "正式採用機能の移行状態を照合しています";
        var checks = adoptedSchemaChecks();
        String expression = checks.stream().map(check -> "IF(" + check + ",1,0)")
                .collect(java.util.stream.Collectors.joining("+"));
        String badExpression = adoptedSchemaIncompatibilities().stream().map(check -> "IF(" + check + ",1,0)")
                .collect(java.util.stream.Collectors.joining("+"));
        String sql = "SELECT CONCAT_WS('|',DATABASE(),(" + expression + "),(" + badExpression + "))";
        String[] fields = mysqlQuery(container, sql, "adopted feature schema inventory").split("\\|", -1);
        require(fields.length == 3 && "tukumo_stage3_verify".equals(fields[0]),
                "The selected verification database identity could not be confirmed.");
        var state = new AdoptedSchemaState(fields[0], Integer.parseInt(fields[1]), checks.size(), Integer.parseInt(fields[2]));
        System.out.printf("Adopted schema: %d/%d objects present; incompatible=%d%n", state.present(), state.expected(), state.incompatible());
        return state;
    }

    private static TrashSchemaState inspectTrashRetentionMigration() throws Exception {
        String probe = "SELECT CONCAT_WS('|', DATABASE(), "
                + "EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todos' AND column_name='trash_expires_at'), "
                + "EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='todos' AND index_name='idx_todos_trash_expiry' GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='trash_expires_at,owner_id'), "
                + metadataTable("tukumo_schema_migrations") + ", "
                + "(IF(" + metadataColumn("todos", "trash_expires_at") + " AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todos' AND column_name='trash_expires_at' AND data_type='datetime' AND is_nullable='YES'),1,0)"
                + "+IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='todos' AND index_name='idx_todos_trash_expiry') AND NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='todos' AND index_name='idx_todos_trash_expiry' GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='trash_expires_at,owner_id'),1,0)"
                + "+IF(" + metadataTable("tukumo_schema_migrations") + " AND NOT (" + metadataColumn("tukumo_schema_migrations", "migration_id")
                + " AND " + metadataColumnType("tukumo_schema_migrations", "migration_id", "varchar")
                + " AND " + metadataColumn("tukumo_schema_migrations", "applied_at")
                + " AND " + metadataColumnType("tukumo_schema_migrations", "applied_at", "datetime")
                + " AND " + metadataIndex("tukumo_schema_migrations", "PRIMARY", "migration_id") + "),1,0)))";
        String output = mysqlQuery(CONTAINER, probe, "FR-052 schema columns/index/history");
        String[] fields = output.split("\\|", -1);
        require(fields.length == 5 && "tukumo_stage3_verify".equals(fields[0]),
                "The selected verification database identity could not be confirmed.");
        boolean column = "1".equals(fields[1]);
        boolean index = "1".equals(fields[2]);
        boolean historyTable = "1".equals(fields[3]);
        boolean compatible = "0".equals(fields[4]);
        boolean migrationRecorded = false;
        if (historyTable && compatible) {
            migrationRecorded = "1".equals(mysqlQuery(CONTAINER,
                    "SELECT EXISTS(SELECT 1 FROM tukumo_schema_migrations WHERE migration_id='FR-052-trash-retention-v1')",
                    "FR-052 migration marker"));
        }
        System.out.printf("FR-052 schema: database=verified, column=%s, index=%s, migration=%s, compatible=%s%n",
                column ? "present" : "missing", index ? "present" : "missing",
                migrationRecorded ? "recorded" : "not recorded", compatible);
        return new TrashSchemaState(column, index, historyTable, migrationRecorded, compatible);
    }

    private static void migrateSchemasWithBackup(MigrationPlan plan) throws Exception {
        var gate = new MigrationGate();
        stage = "移行前バックアップ対象と検証データを確認しています";
        System.out.println("[5/13] " + stage);
        Path backupDirectory = backupDirectory();
        String runId = UUID.randomUUID().toString().replace("-", "");
        Path encryptedBackup = backupDirectory.resolve("initial-migration-" + runId + ".sql.aesgcm");
        Path protectedKey = backupDirectory.resolve("initial-migration-" + runId + ".key.dpapi");
        Path manifest = backupDirectory.resolve("initial-migration-" + runId + ".properties");
        stage = "[5.1/13] 検証コンテナのローカルimage IDを確認しています";
        String image = inspect("{{.Image}}");
        require(image.matches("sha256:[a-f0-9]{64}"), "The existing verification container image identity is invalid.");
        String before = verificationDataSnapshot(CONTAINER, "移行前");
            verifyForeignKeyIntegrity(CONTAINER, "移行前");
        String snapshotHash = sha256Text(before);
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        String tempContainer = "tukumo-fr052-restore-" + runId.substring(0, 12);
        boolean tempStarted = false;
        boolean migrationStarted = false;
        try {
            stage = "移行前バックアップを暗号化して保存しています";
            System.out.println(stage);
            Files.writeString(protectedKey, protectForCurrentUser(key), StandardCharsets.US_ASCII,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            backupDatabase(encryptedBackup, key);
            String digest = sha256(encryptedBackup);
            writeBackupManifest(manifest, runId, digest, snapshotHash, encryptedBackup, "backup-created");
            require(Files.size(encryptedBackup) > 32 && Files.size(protectedKey) > 0,
                    "Encrypted backup verification failed.");
            gate.backupComplete(true);

            stage = "隔離された一時環境でバックアップの復元を確認しています";
            System.out.println("[6/13] " + stage);
            docker("run", "--pull=never", "-d", "--network", "none", "--tmpfs", "/var/lib/mysql:rw,noexec,nosuid,size=1g",
                    "--env", "MYSQL_ALLOW_EMPTY_PASSWORD=yes", "--name", tempContainer, image);
            tempStarted = true;
            awaitTemporaryMysql(tempContainer);
            restoreEncryptedBackup(encryptedBackup, protectedKey, tempContainer, key);
            require(before.equals(verificationDataSnapshot(tempContainer, "隔離復元後")),
                    "Restored verification data counts do not match the source snapshot.");
            verifyForeignKeyIntegrity(tempContainer, "隔離復元後");
            gate.restoreVerified(true);
            writeBackupManifest(manifest, runId, digest, snapshotHash, encryptedBackup, "restore-verified");

            stage = "隔離環境で移行SQLを事前検証しています";
            System.out.println("[7/13] " + stage);
            if (plan.adoptedFeaturesRequired()) {
                stage = "隔離環境へ正式採用機能SQLを適用しています";
                applyAdoptedFeatureSql(tempContainer);
                AdoptedSchemaState simulatedAdopted = inspectAdoptedFeatureMigration(tempContainer);
                require(simulatedAdopted.complete() && simulatedAdopted.consistent(),
                        "Adopted-feature migration preflight did not produce a compatible complete schema.");
            }
            if (plan.trashRetentionRequired()) {
                stage = "隔離環境へFR-052 SQLを適用しています";
                applyMigrationSql(tempContainer);
            }
            AdoptedSchemaState simulatedAdopted = inspectAdoptedFeatureMigration(tempContainer);
            TrashSchemaState simulated = inspectTrashRetentionMigration(tempContainer);
            require(simulatedAdopted.complete() && simulatedAdopted.consistent() && simulated.complete() && simulated.compatible(),
                    "Migration preflight did not produce both compatible schemas in isolation.");
            verifyRetentionRows(tempContainer);
            verifyForeignKeyIntegrity(tempContainer, "隔離SQL検証後");
            String afterSimulation = verificationDataSnapshot(tempContainer, "隔離SQL検証後");
            require(before.equals(afterSimulation), "Migration simulation changed protected row counts.");
            gate.sqlPrevalidated(true);
            writeBackupManifest(manifest, runId, digest, snapshotHash, encryptedBackup, "sql-preflight-verified");

            stage = "検証DBの移行前データ整合性を確認しています";
            require(before.equals(verificationDataSnapshot(CONTAINER, "移行直前")),
                    "Verification DB changed after backup; migration was not started.");
            gate.sourceIntegrityVerified(true);
            require(gate.mayApplyMigration(), "FR-052 migration safety gate did not authorize apply.");
            writeBackupManifest(manifest, runId, digest, snapshotHash, encryptedBackup, "migration-authorized");
            stage = "検証DBへ必要な移行SQLを適用しています";
            System.out.println("[8/13] " + stage);
            writeBackupManifest(manifest, runId, digest, snapshotHash, encryptedBackup, "migration-in-progress");
            migrationStarted = true;
            if (plan.adoptedFeaturesRequired()) {
                stage = "検証DBへ正式採用機能SQLを適用しています";
                applyAdoptedFeatureSql(CONTAINER);
                AdoptedSchemaState appliedAdopted = inspectAdoptedFeatureMigration(CONTAINER);
                require(appliedAdopted.complete() && appliedAdopted.consistent(),
                        "Adopted-feature migration did not produce a compatible complete schema.");
            }
            if (plan.trashRetentionRequired()) {
                stage = "検証DBへFR-052 SQLを適用しています";
                applyMigrationSql(CONTAINER);
            }
            gate.migrationApplied(true);
            AdoptedSchemaState migratedAdopted = inspectAdoptedFeatureMigration(CONTAINER);
            TrashSchemaState migrated = inspectTrashRetentionMigration(CONTAINER);
            require(migratedAdopted.complete() && migratedAdopted.consistent() && migrated.complete() && migrated.compatible(),
                    "Migrations did not produce both compatible schemas.");
            verifyRetentionRows(CONTAINER);
            verifyForeignKeyIntegrity(CONTAINER, "移行直後");

            stage = "移行前後のデータ整合性を確認しています";
            System.out.println("[9/13] " + stage);
            String after = verificationDataSnapshot(CONTAINER, "移行直後");
            require(before.equals(after), "Protected table row counts changed during migration. Encrypted backup retained: " + encryptedBackup.getFileName() + ".");
            gate.postIntegrityVerified(true);
            writeBackupManifest(manifest, runId, digest, snapshotHash, encryptedBackup, "migration-verified");
            System.out.println("Encrypted rollback backup retained outside the workspace: " + encryptedBackup.getFileName());
        } catch (Exception failure) {
            if (tempStarted) recordIsolatedDiagnostics(tempContainer, stage);
            if (migrationStarted) {
                System.err.println("Migration phase failed after apply began. No automatic rollback or data deletion was attempted.");
                System.err.println("Encrypted pre-migration backup retained outside the workspace: " + encryptedBackup.getFileName());
                System.err.println("Recovery procedure: restore only into a separate isolated instance first, compare counts, then have an operator choose recovery; never overwrite the source volume automatically.");
            }
            throw failure;
        } finally {
            Arrays.fill(key, (byte) 0);
            if (tempStarted) {
                try { docker("rm", "-f", tempContainer); }
                catch (Exception cleanup) { System.err.println("Isolated temporary restore environment cleanup needs attention."); }
            }
        }
    }

    private static Path backupDirectory() throws Exception {
        String configured = System.getenv("TUKUMO_VERIFICATION_BACKUP_DIR");
        String localAppData = Objects.toString(System.getenv("LOCALAPPDATA"), "");
        require((configured != null && !configured.isBlank()) || !localAppData.isBlank(),
                "Configure an approved backup folder outside the workspace before initial migration.");
        Path directory = configured == null || configured.isBlank()
                ? Path.of(localAppData, "Tsukumo", "verification-backups") : Path.of(configured);
        Files.createDirectories(directory);
        Path real = directory.toRealPath();
        require(!real.startsWith(ROOT), "Backup directory must be outside the workspace and Git-managed files.");
        require(Files.isDirectory(real) && Files.isWritable(real), "The secure backup directory is not writable.");
        return real;
    }

    private static void backupDatabase(Path output, byte[] key) throws Exception {
        String command = "MYSQL_PWD=\"$MYSQL_ROOT_PASSWORD\" exec mysqldump -uroot --single-transaction --no-tablespaces --routines --events --triggers --hex-blob --databases tukumo_stage3_verify";
        System.out.printf("診断: %s / docker exec mysqldump（標準出力は暗号化して保存）%n", stage);
        Process dump;
        try { dump = builder(dockerCommand("exec", CONTAINER, "sh", "-c", command)).start(); }
        catch (IOException e) { throw new SafeFailure("docker exec mysqldump: process start failed; no SQL output was saved."); }
        var stdout = dump.getInputStream();
        var stderr = drain(dump.getErrorStream());
        ProcessWatchdog watchdog = killAfter(dump, Duration.ofMinutes(20), "移行前バックアップ");
        byte[] nonce = new byte[12];
        new java.security.SecureRandom().nextBytes(nonce);
        long bytes = 0;
        try {
            try (var raw = Files.newOutputStream(output, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                raw.write(nonce);
                try (var encrypted = new javax.crypto.CipherOutputStream(raw,
                        cipher(javax.crypto.Cipher.ENCRYPT_MODE, key, nonce))) {
                    bytes = stdout.transferTo(encrypted);
                }
            }
            boolean finished = dump.waitFor(20, java.util.concurrent.TimeUnit.MINUTES);
            if (!finished) dump.destroyForcibly();
            String error = stderr.get(5, java.util.concurrent.TimeUnit.SECONDS);
            boolean timedOut = !finished || watchdog.timedOut().get();
            require(!timedOut && finished && dump.exitValue() == 0 && bytes > 0,
                    processFailureSummary("docker.exe", "mysqldump to encrypted stream", finished ? dump.exitValue() : -1,
                            timedOut, bytes == 0 ? "" : "encrypted bytes", error) + ".");
        } finally {
            watchdog.thread().interrupt();
            if (dump.isAlive()) dump.destroyForcibly();
        }
    }

    private static void restoreEncryptedBackup(Path backup, Path protectedKey, String container, byte[] fallbackKey) throws Exception {
        byte[] key = unprotectForCurrentUser(Files.readString(protectedKey, StandardCharsets.US_ASCII));
        Process restore = null;
        ProcessWatchdog watchdog = null;
        try {
            require(java.security.MessageDigest.isEqual(key, fallbackKey), "Protected backup key verification failed.");
            System.out.printf("診断: %s / docker exec mysql（暗号化バックアップを復号し標準入力へ送信）%n", stage);
            restore = builder(dockerCommand("exec", "-i", container, "mysql", "-uroot")).start();
            var stdout = drain(restore.getInputStream());
            var stderr = drain(restore.getErrorStream());
            watchdog = killAfter(restore, Duration.ofMinutes(20), "隔離復元");
            try (var raw = Files.newInputStream(backup); var stdin = restore.getOutputStream()) {
                byte[] nonce = raw.readNBytes(12);
                require(nonce.length == 12, "Encrypted backup is truncated.");
                try (var encrypted = new javax.crypto.CipherInputStream(raw,
                        cipher(javax.crypto.Cipher.DECRYPT_MODE, key, nonce))) {
                    encrypted.transferTo(stdin);
                }
            }
            boolean finished = restore.waitFor(20, java.util.concurrent.TimeUnit.MINUTES);
            if (!finished) restore.destroyForcibly();
            String output = stdout.get(5, java.util.concurrent.TimeUnit.SECONDS);
            String error = stderr.get(5, java.util.concurrent.TimeUnit.SECONDS);
            boolean timedOut = !finished || watchdog.timedOut().get();
            require(finished && !timedOut && restore.exitValue() == 0,
                    processFailureSummary("docker.exe", "mysql isolated restore", finished ? restore.exitValue() : -1,
                            timedOut, output, error) + ".");
        } finally {
            if (watchdog != null) watchdog.thread().interrupt();
            Arrays.fill(key, (byte) 0);
            if (restore != null && restore.isAlive()) restore.destroyForcibly();
        }
    }

    private static void awaitTemporaryMysql(String container) throws Exception {
        Instant deadline = Instant.now().plusSeconds(120);
        stage = "隔離MySQLの起動完了を確認しています";
        System.out.printf("診断: %s / docker exec mysqladmin ping%n", stage);
        String last = "not ready";
        do {
            Process probe = builder(dockerCommand("exec", container, "mysqladmin", "ping", "-uroot", "--silent")).start();
            var stdout = drain(probe.getInputStream());
            var stderr = drain(probe.getErrorStream());
            if (probe.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) && probe.exitValue() == 0) {
                stdout.get(2, java.util.concurrent.TimeUnit.SECONDS);
                stderr.get(2, java.util.concurrent.TimeUnit.SECONDS);
                try {
                    String first = mysqlSocketProbe(container, "temporary MySQL authenticated readiness");
                    Thread.sleep(250);
                    String second = mysqlSocketProbe(container, "temporary MySQL stable readiness");
                    if ("1".equals(first) && "1".equals(second)) return;
                    last = "authenticated SQL readiness returned an unexpected result";
                } catch (SafeFailure unavailable) {
                    last = unavailable.getMessage();
                    if (!isTransientMysqlConnectionFailure(unavailable)) throw unavailable;
                }
                Thread.sleep(500);
                continue;
            }
            if (!probe.isAlive()) {
                try { last = processFailureSummary("docker.exe", "mysqladmin ping", probe.exitValue(), false,
                        stdout.get(2, java.util.concurrent.TimeUnit.SECONDS), stderr.get(2, java.util.concurrent.TimeUnit.SECONDS)); }
                catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException ignored) { last = "mysqladmin output unavailable"; }
            }
            if (probe.isAlive()) probe.destroyForcibly();
            Thread.sleep(1000);
        } while (Instant.now().isBefore(deadline));
        throw new SafeFailure("Isolated MySQL did not become ready within 120 seconds; " + last + ".");
    }

    private record ProcessWatchdog(Thread thread, java.util.concurrent.atomic.AtomicBoolean timedOut) {}

    private static ProcessWatchdog killAfter(Process process, Duration duration, String task) {
        var timedOut = new java.util.concurrent.atomic.AtomicBoolean();
        Thread thread = Thread.ofVirtual().start(() -> {
            try { Thread.sleep(duration); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            if (process.isAlive()) {
                timedOut.set(true);
                System.err.println(task + " timed out; stopping its client process.");
                process.destroyForcibly();
            }
        });
        return new ProcessWatchdog(thread, timedOut);
    }

    private static void applyMigrationSql(String container) throws Exception {
        applyMigrationSql(container, "add-trash-retention.sql");
    }

    private static void applyAdoptedFeatureSql(String container) throws Exception {
        applyMigrationSql(container, "add-adopted-feature-schema.sql");
    }

    private static void applyMigrationSql(String container, String fileName) throws Exception {
        require(Set.of("add-trash-retention.sql", "add-adopted-feature-schema.sql").contains(fileName),
                "Migration SQL file is not approved for the initial verification workflow.");
        byte[] sql = Files.readAllBytes(ROOT.resolve("docs/migrations").resolve(fileName));
        String shell = container.equals(CONTAINER)
                ? "MYSQL_PWD=\"$MYSQL_ROOT_PASSWORD\" exec mysql -uroot --database=tukumo_stage3_verify"
                : "exec mysql -uroot --database=tukumo_stage3_verify";
        System.out.printf("診断: %s / docker exec mysql migration stdin（SQL内容は表示しません）%n", stage);
        Process process = builder(dockerCommand("exec", "-i", container, "sh", "-c", shell)).start();
        var stdout = drain(process.getInputStream());
        var stderr = drain(process.getErrorStream());
        try {
            try (var stdin = process.getOutputStream()) { stdin.write(sql); }
            boolean finished = process.waitFor(2, java.util.concurrent.TimeUnit.MINUTES);
            if (!finished) process.destroyForcibly();
            String error = stderr.get(5, java.util.concurrent.TimeUnit.SECONDS);
            String output = stdout.get(5, java.util.concurrent.TimeUnit.SECONDS);
            require(finished && process.exitValue() == 0,
                    processFailureSummary("docker.exe", "mysql " + fileName + " stdin", finished ? process.exitValue() : -1,
                            !finished, output, error) + ".");
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private static TrashSchemaState inspectTrashRetentionMigration(String container) throws Exception {
        String sql = "SELECT CONCAT_WS('|',DATABASE(),EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todos' AND column_name='trash_expires_at'),EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='todos' AND index_name='idx_todos_trash_expiry' GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='trash_expires_at,owner_id'),"
                + metadataTable("tukumo_schema_migrations") + ", (IF(" + metadataColumn("todos", "trash_expires_at")
                + " AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todos' AND column_name='trash_expires_at' AND data_type='datetime' AND is_nullable='YES'),1,0)"
                + "+IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='todos' AND index_name='idx_todos_trash_expiry') AND NOT EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='todos' AND index_name='idx_todos_trash_expiry' GROUP BY index_name HAVING GROUP_CONCAT(column_name ORDER BY seq_in_index)='trash_expires_at,owner_id'),1,0)"
                + "+IF(" + metadataTable("tukumo_schema_migrations") + " AND NOT (" + metadataColumn("tukumo_schema_migrations", "migration_id")
                + " AND " + metadataColumnType("tukumo_schema_migrations", "migration_id", "varchar")
                + " AND " + metadataColumn("tukumo_schema_migrations", "applied_at")
                + " AND " + metadataColumnType("tukumo_schema_migrations", "applied_at", "datetime")
                + " AND " + metadataIndex("tukumo_schema_migrations", "PRIMARY", "migration_id") + "),1,0)))";
        stage = "FR-052スキーマ状態を読み取っています";
        String[] fields = mysqlQuery(container, sql, "FR-052 schema columns/index/history").split("\\|", -1);
        require(fields.length == 5 && "tukumo_stage3_verify".equals(fields[0]), "Selected verification database identity could not be confirmed.");
        boolean history = "1".equals(fields[3]);
        boolean compatible = "0".equals(fields[4]);
        boolean marker = history && compatible && "1".equals(mysqlQuery(container,
                "SELECT EXISTS(SELECT 1 FROM tukumo_schema_migrations WHERE migration_id='FR-052-trash-retention-v1')",
                "FR-052 migration marker"));
        return new TrashSchemaState("1".equals(fields[1]), "1".equals(fields[2]), history, marker, compatible);
    }

    private static void restoreBackupToIsolated(String runId) throws Exception {
        require(Runtime.version().feature() == 21, "This recovery command requires the existing Java 21 runtime.");
        require(runId.matches("[a-f0-9]{32}"), "Use the 32-character runId from the backup manifest.");
        Path directory = backupDirectory();
        String prefix = Files.isRegularFile(directory.resolve("initial-migration-" + runId + ".sql.aesgcm"))
                ? "initial-migration-" : "fr052-";
        Path backup = directory.resolve(prefix + runId + ".sql.aesgcm");
        Path protectedKey = directory.resolve(prefix + runId + ".key.dpapi");
        Path manifestPath = directory.resolve(prefix + runId + ".properties");
        require(Files.isRegularFile(backup) && Files.isRegularFile(protectedKey) && Files.isRegularFile(manifestPath),
                "Encrypted backup set is incomplete.");
        var manifest = new Properties();
        try (var reader = Files.newBufferedReader(manifestPath, StandardCharsets.UTF_8)) { manifest.load(reader); }
        require(runId.equals(manifest.getProperty("runId"))
                && "tukumo_stage3_verify".equals(manifest.getProperty("database"))
                && VOLUME.equals(manifest.getProperty("volume")), "Backup manifest target does not match the verification DB.");
        require(sha256(backup).equals(manifest.getProperty("sha256")), "Encrypted backup SHA-256 does not match its manifest.");
        require(blankEnv("DOCKER_HOST") && (blankEnv("DOCKER_CONTEXT")
                || CONTEXT.equals(System.getenv("DOCKER_CONTEXT")))
                && CONTEXT.equals(capture(List.of("docker", "context", "show"), null))
                && "npipe:////./pipe/dockerDesktopLinuxEngine".equals(docker("context", "inspect", CONTEXT, "--format", "{{.Endpoints.docker.Host}}")),
                "Recovery requires the registered local Docker context.");
        require(!docker("info", "--format", "{{.ServerVersion}}").isBlank(), "Local Docker Engine is unavailable.");
        var mounts = inspect("{{range .Mounts}}{{println .Destination .Type .Name}}{{end}}").lines()
                .filter(line -> line.startsWith("/var/lib/mysql ")).toList();
        require(mounts.equals(List.of("/var/lib/mysql volume " + VOLUME)), "Source verification volume identity changed.");
        String image = inspect("{{.Image}}");
        require(image.matches("sha256:[a-f0-9]{64}"), "Source MySQL image identity is invalid.");
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String recoveryContainer = "tukumo-fr052-recovery-" + suffix;
        String recoveryVolume = "tukumo-fr052-recovery-" + suffix;
        require(docker("volume", "ls", "--format", "{{.Name}}").lines().noneMatch(recoveryVolume::equals),
                "A recovery volume with the generated name already exists.");
        stage = "保存済みバックアップを新しい隔離volumeへ復元しています";
        System.out.println(stage + "（元の検証volumeには書き込みません）");
        docker("volume", "create", "--label", "com.tukumo.fr052.recovery=" + runId, recoveryVolume);
        docker("run", "--pull=never", "-d", "--network", "none", "--mount",
                "type=volume,source=" + recoveryVolume + ",target=/var/lib/mysql", "--env",
                "MYSQL_ALLOW_EMPTY_PASSWORD=yes", "--label", "com.tukumo.fr052.recovery=" + runId,
                "--name", recoveryContainer, image);
        awaitTemporaryMysql(recoveryContainer);
        byte[] key = unprotectForCurrentUser(Files.readString(protectedKey, StandardCharsets.US_ASCII));
        try {
            restoreEncryptedBackup(backup, protectedKey, recoveryContainer, key);
            String snapshotHash = manifest.getProperty("rowCountSnapshotSha256", "");
            require(!snapshotHash.isBlank() && snapshotHash.equals(sha256Text(verificationDataSnapshot(recoveryContainer, "隔離復旧先"))),
                    "Restored table row counts do not match the backup manifest.");
        } finally { Arrays.fill(key, (byte) 0); }
        System.out.println("隔離復元を確認しました。container=" + recoveryContainer + " volume=" + recoveryVolume + "。元DBと接続ポートは未変更です。");
        System.out.println("隔離環境は確認後も保持します。不要になった時だけ、表示された専用container/volumeを別途確認して削除してください。");
    }

    private static String verificationDataSnapshot(String container, String reason) throws Exception {
        stage = reason + "の対象テーブル名を読み取っています";
        String tables = mysqlQuery(container,
                snapshotTablesSql(), reason + " table inventory");
        List<String> discovered = tables.lines().toList();
        require(discovered.stream().allMatch(name -> name.matches("[A-Za-z0-9_]+")),
                "Snapshot contains a table name outside the supported safe identifier set.");
        List<String> names = discovered.stream().filter(name -> !name.equals("tukumo_schema_migrations")).toList();
        require(!names.isEmpty(), "Verification DB contains no recognizable tables.");
        stage = reason + "の各テーブル行数を読み取っています";
        return mysqlQuery(container, snapshotCountsSql(names), reason + " table row counts");
    }

    static String snapshotTablesSql() {
        return "SELECT table_name FROM information_schema.tables WHERE table_schema='tukumo_stage3_verify' AND table_type='BASE TABLE' ORDER BY table_name";
    }

    static String snapshotCountsSql(List<String> names) {
        if (names.isEmpty() || names.stream().anyMatch(name -> !name.matches("[A-Za-z0-9_]+")
                || name.equals("tukumo_schema_migrations")))
            throw new IllegalArgumentException("Snapshot table names are invalid.");
        return names.stream().sorted().map(name -> "SELECT '" + name + "',COUNT(*) FROM `" + name + "` HAVING COUNT(*)>0")
                .collect(java.util.stream.Collectors.joining(" UNION ALL ")) + " ORDER BY 1";
    }

    private static void verifyRetentionRows(String container) throws Exception {
        stage = "通常行に忘れ処の期限が付いていないことを確認しています";
        String result = mysqlQuery(container, "SELECT COUNT(*) FROM todos WHERE deleted_at IS NULL AND trash_expires_at IS NOT NULL", "FR-052 active row expiry check");
        require("0".equals(result), "Active rows unexpectedly have trash deadlines.");
    }

    private record ForeignKeyKey(String table, String name, String referencedTable) {}
    record ForeignKeyColumn(String column, String referencedColumn, int ordinal) {}

    static String foreignKeyOrphanSql(String child, String parent, List<ForeignKeyColumn> columns) {
        Pattern identifier = Pattern.compile("[A-Za-z0-9_$]+");
        if (!identifier.matcher(child).matches() || !identifier.matcher(parent).matches() || columns.isEmpty()
                || columns.stream().anyMatch(column -> !identifier.matcher(column.column()).matches()
                || !identifier.matcher(column.referencedColumn()).matches()))
            throw new IllegalArgumentException("Foreign key metadata contains an unsafe identifier.");
        String join = columns.stream().sorted(Comparator.comparingInt(ForeignKeyColumn::ordinal))
                .map(column -> "c.`" + column.column() + "`=p.`" + column.referencedColumn() + "`")
                .collect(java.util.stream.Collectors.joining(" AND "));
        String nonNull = columns.stream().map(column -> "c.`" + column.column() + "` IS NOT NULL")
                .collect(java.util.stream.Collectors.joining(" OR "));
        String parentKey = columns.stream().sorted(Comparator.comparingInt(ForeignKeyColumn::ordinal)).toList().getFirst().referencedColumn();
        return "SELECT COUNT(*) FROM `" + child + "` c LEFT JOIN `" + parent + "` p ON " + join
                + " WHERE (" + nonNull + ") AND p.`" + parentKey + "` IS NULL";
    }

    private static void verifyForeignKeyIntegrity(String container, String reason) throws Exception {
        stage = reason + "の関連データと外部キーを確認しています";
        String metadata = "SELECT CONCAT_WS('|',table_name,constraint_name,column_name,referenced_table_name,referenced_column_name,ordinal_position) "
                + "FROM information_schema.key_column_usage WHERE constraint_schema=DATABASE() AND referenced_table_name IS NOT NULL "
                + "ORDER BY table_name,constraint_name,ordinal_position";
        var groups = new LinkedHashMap<ForeignKeyKey, List<ForeignKeyColumn>>();
        for (String line : mysqlQuery(container, metadata, "foreign key relationship inventory").lines().toList()) {
            String[] fields = line.split("\\|", -1);
            require(fields.length == 6 && fields[0].matches("[A-Za-z0-9_$]+") && fields[1].matches("[A-Za-z0-9_$]+")
                            && fields[2].matches("[A-Za-z0-9_$]+") && fields[3].matches("[A-Za-z0-9_$]+")
                            && fields[4].matches("[A-Za-z0-9_$]+"),
                    "Foreign key metadata was not safe to use for an integrity query.");
            var key = new ForeignKeyKey(fields[0], fields[1], fields[3]);
            groups.computeIfAbsent(key, ignored -> new ArrayList<>())
                    .add(new ForeignKeyColumn(fields[2], fields[4], Integer.parseInt(fields[5])));
        }
        int checked = 0;
        for (var entry : groups.entrySet()) {
            String sql = foreignKeyOrphanSql(entry.getKey().table(), entry.getKey().referencedTable(), entry.getValue());
            String result = mysqlQuery(container, sql, "foreign key orphan count");
            require("0".equals(result), "Foreign key orphan rows were found; migration stopped without changing source data.");
            checked++;
        }
        require(checked > 0, "No foreign-key relationships were found in the verification database.");
        System.out.printf("Foreign key integrity: %d relationships checked; orphan rows=0.%n", checked);
    }

    private static String mysqlQuery(String container, String sql) throws Exception {
        return mysqlQuery(container, sql, "MySQL read-only query");
    }

    private static String mysqlQuery(String container, String sql, String operation) throws Exception {
        ProcessInvocation invocation = mysqlQueryInvocation(container, sql);
        System.out.printf("DB read-only operation=%s%n", safeActionLabel(operation));
        return retryReadOnly(() -> capture(invocation.command(), invocation.stdin(), operation, Duration.ofMinutes(2)), 5, 250, 2000);
    }

    @FunctionalInterface interface ReadOnlyOperation<T> { T run() throws Exception; }

    static <T> T retryReadOnly(ReadOnlyOperation<T> operation, int maxAttempts, long initialDelayMs, long maxDelayMs) throws Exception {
        if (maxAttempts < 1 || initialDelayMs < 0 || maxDelayMs < initialDelayMs)
            throw new IllegalArgumentException("Invalid bounded read retry policy.");
        for (int attempt = 1; ; attempt++) {
            try { return operation.run(); }
            catch (SafeFailure failure) {
                if (attempt >= maxAttempts || !isTransientMysqlConnectionFailure(failure)) throw failure;
                long delay = Math.min(maxDelayMs, initialDelayMs << Math.min(attempt - 1, 20));
                System.out.printf("Temporary MySQL connection failure; retrying read-only operation after %dms.%n", delay);
                Thread.sleep(delay);
            }
        }
    }

    private static boolean isTransientMysqlConnectionFailure(SafeFailure failure) {
        return isTransientMysqlConnectionFailure(Objects.toString(failure.getMessage(), ""));
    }

    private static boolean isTransientMysqlConnectionFailure(String rawMessage) {
        String message = Objects.toString(rawMessage, "").toLowerCase(Locale.ROOT);
        return message.contains("2002") || message.contains("2003") || message.contains("connection unavailable")
                || message.contains("connection refused");
    }
    private static String mysqlSocketProbe(String container, String operation) throws Exception {
        String delimiter = "__TUKUMO_PROBE_" + UUID.randomUUID().toString().replace("-", "") + "__";
        String script = "exec mysql --protocol=SOCKET -uroot --batch --skip-column-names <<'" + delimiter
                + "'\nSELECT 1;\n" + delimiter + "\n";
        return capture(dockerCommand("exec", "-i", container, "sh"), script, operation, Duration.ofSeconds(10));
    }

    private static void recordIsolatedDiagnostics(String container, String failedAction) {
        String status = "unavailable", exit = "unavailable", oom = "unavailable", restarts = "unavailable", mysqlError = "none";
        try {
            String[] fields = docker("inspect", "--format", "{{.State.Status}}|{{.State.ExitCode}}|{{.State.OOMKilled}}|{{.RestartCount}}", container).split("\\|", -1);
            if (fields.length == 4) { status = fields[0]; exit = fields[1]; oom = fields[2]; restarts = fields[3]; }
        } catch (Exception ignored) { status = "container-not-inspectable"; }
        try {
            String logs = capture(dockerCommand("logs", "--tail", "300", container), null,
                    "isolated MySQL numeric diagnostic scan", Duration.ofSeconds(10));
            var matcher = java.util.regex.Pattern.compile("(?i)(?:error\\s+|mysql error\\s*#?)(\\d{4,5})").matcher(logs);
            while (matcher.find()) mysqlError = matcher.group(1);
        } catch (Exception ignored) { }
        System.err.printf("Isolated MySQL diagnostics: status=%s exit=%s oomKilled=%s restartCount=%s mysqlError=%s failedAction=%s%n",
                status, exit, oom, restarts, mysqlError, safeActionLabel(failedAction));
    }

    private static String safeActionLabel(String value) {
        String safe = Objects.toString(value, "unknown").replaceAll("[\\r\\n\\t]", " ");
        return safe.substring(0, Math.min(80, safe.length()));
    }
    record ProcessInvocation(List<String> command, String stdin) {}

    static ProcessInvocation mysqlQueryInvocation(String container, String sql) {
        String delimiter = "__TUKUMO_SQL_" + UUID.randomUUID().toString().replace("-", "") + "__";
        if (sql.contains(delimiter)) throw new IllegalArgumentException("Generated SQL contains the stdin delimiter.");
        String auth = container.equals(CONTAINER) ? "export MYSQL_PWD=\"$MYSQL_ROOT_PASSWORD\"\n" : "";
        String script = auth + "exec mysql -uroot --database=tukumo_stage3_verify --batch --skip-column-names <<'"
                + delimiter + "'\n" + sql + "\n" + delimiter + "\n";
        return new ProcessInvocation(List.copyOf(dockerCommand("exec", "-i", container, "sh")), script);
    }

    static javax.crypto.Cipher cipher(int mode, byte[] key, byte[] nonce) throws Exception {
        var cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new javax.crypto.spec.SecretKeySpec(key, "AES"), new javax.crypto.spec.GCMParameterSpec(128, nonce));
        return cipher;
    }

    static String protectForCurrentUser(byte[] key) throws Exception {
        return dpapi("Protect", Base64.getEncoder().encodeToString(key));
    }

    static byte[] unprotectForCurrentUser(String protectedValue) throws Exception {
        return Base64.getDecoder().decode(dpapi("Unprotect", protectedValue.strip()));
    }

    private static String dpapi(String operation, String input) throws Exception {
        String script = "$ErrorActionPreference='Stop'; Add-Type -AssemblyName System.Security; $v=[Console]::In.ReadToEnd(); $b=[Convert]::FromBase64String($v); "
                + (operation.equals("Protect")
                        ? "$r=[Security.Cryptography.ProtectedData]::Protect($b,$null,[Security.Cryptography.DataProtectionScope]::CurrentUser);"
                        : "$r=[Security.Cryptography.ProtectedData]::Unprotect($b,$null,[Security.Cryptography.DataProtectionScope]::CurrentUser);")
                + "[Console]::Out.Write([Convert]::ToBase64String($r))";
        Process process = builder(List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)).start();
        var stdout = drain(process.getInputStream());
        var stderr = drain(process.getErrorStream());
        try {
            try (var stdin = process.getOutputStream()) { stdin.write(input.getBytes(StandardCharsets.US_ASCII)); }
            if (!process.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
                throw new SafeFailure("Windows user-key protection timed out; PowerShell was stopped.");
            }
            String output = stdout.get(2, java.util.concurrent.TimeUnit.SECONDS).strip();
            String error = stderr.get(2, java.util.concurrent.TimeUnit.SECONDS);
            require(process.exitValue() == 0 && !output.isBlank(),
                    processFailureSummary("powershell.exe", "DPAPI " + operation, process.exitValue(), false, output, error) + ".");
            return output;
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private static String sha256(Path file) throws Exception {
        var digest = java.security.MessageDigest.getInstance("SHA-256");
        try (var input = Files.newInputStream(file)) {
            byte[] buffer = new byte[65536];
            for (int read; (read = input.read(buffer)) >= 0;) digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static String sha256Text(String value) throws Exception {
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private static void writeBackupManifest(Path file, String runId, String digest, Path backup) throws IOException {
        writeBackupManifest(file, runId, digest, "", backup, "backup-and-restore-pending");
    }

    private static void writeBackupManifest(Path file, String runId, String digest, String snapshotHash, Path backup) throws IOException {
        writeBackupManifest(file, runId, digest, snapshotHash, backup, "backup-and-restore-pending");
    }

    private static void writeBackupManifest(Path file, String runId, String digest, String snapshotHash, Path backup, String status) throws IOException {
        var values = new Properties();
        values.setProperty("runId", runId);
        values.setProperty("createdAt", Instant.now().toString());
        values.setProperty("database", "tukumo_stage3_verify");
        values.setProperty("container", CONTAINER);
        values.setProperty("volume", VOLUME);
        values.setProperty("encryptedBackup", backup.getFileName().toString());
        values.setProperty("sha256", digest);
        values.setProperty("rowCountSnapshotSha256", snapshotHash);
        values.setProperty("status", status);
        try (var writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            values.store(writer, "FR-052 initial verification migration; encrypted backup; no credentials");
        }
    }

    private record Managed(ProcessHandle process, Path jar) {}

    private static Managed managedListener() throws Exception {
        var ports = listeners();
        if (ports.isEmpty()) return null;
        require(ports.size() == 1 && Files.isRegularFile(STATE),
                "8083 is occupied by an unmanaged process. Verify and stop it manually.");
        var state = new Properties();
        try (var reader = Files.newBufferedReader(STATE)) { state.load(reader); }
        long pid = Long.parseLong(state.getProperty("pid"));
        Path jar = Path.of(state.getProperty("jar")).toAbsolutePath().normalize();
        require(ports.contains(pid) && jar.startsWith(WORK) && jar.getParent().getParent().equals(WORK)
                && jar.getParent().getFileName().toString().matches("[0-9a-f]{32}") && jar.getFileName().toString().equals(JAR)
                && Files.isRegularFile(jar), "The 8083 listener does not match the recorded JAR.");
        var process = ProcessHandle.of(pid).orElseThrow(() -> new SafeFailure("The recorded process exited."));
        require(process.info().startInstant().map(Instant::toString).orElse("").equals(state.getProperty("started"))
                && process.info().command().orElse("").equalsIgnoreCase(JAVA.toString()),
                "The PID, start time or Java executable does not match the launch record.");
        String details = capture(List.of(JAVA.resolveSibling("jcmd.exe").toString(), Long.toString(pid), "VM.command_line"), null);
        require(details.lines().anyMatch(line -> line.equals("java_command: " + String.join(" ", appArguments(jar).subList(1, appArguments(jar).size())))),
                "The running JVM did not confirm the expected absolute JAR path and arguments.");
        require(listeners().equals(Set.of(pid)) && process.isAlive(), "The 8083 listener changed during verification.");
        return new Managed(process, jar);
    }

    private static List<String> appArguments(Path jar) {
        return List.of("-jar", jar.toString(), "--server.address=127.0.0.1", "--server.port=8083",
                "--spring.datasource.url=" + DB, "--spring.datasource.username=root",
                "--spring.ai.mcp.server.enabled=false");
    }

    private static Process launch(Path jar) throws IOException {
        var command = new ArrayList<String>();
        command.add(JAVA.toString());
        command.addAll(appArguments(jar));
        Process process = builder(command).start();
        LAUNCH_DIAGNOSTICS.put(process.pid(), new LaunchDiagnostics(drainTail(process.getInputStream()),
                drainTail(process.getErrorStream())));
        return process;
    }

    private static void confirm(Process process, Path jar) throws Exception {
        Instant deadline = Instant.now().plusSeconds(90);
        int lastHttpStatus = -1;
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:8083/login")).timeout(Duration.ofSeconds(3)).build();
        do {
            require(process.isAlive(), startupDiagnostic(process, false, lastHttpStatus));
            var ports = listeners();
            require(ports.isEmpty() || ports.equals(Set.of(process.pid())), "A different process acquired 8083.");
            if (!ports.isEmpty()) {
                try {
                    int statusCode = HTTP.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                    lastHttpStatus = statusCode;
                    if (statusCode == 200) {
                        var state = new Properties();
                        state.setProperty("pid", Long.toString(process.pid()));
                        state.setProperty("started", process.info().startInstant().orElseThrow().toString());
                        state.setProperty("jar", jar.toString());
                        Path pending = Files.createTempFile(WORK, "active-", ".tmp");
                        try {
                            try (var writer = Files.newBufferedWriter(pending)) { state.store(writer, null); }
                            Files.move(pending, STATE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                        } finally { Files.deleteIfExists(pending); }
                        LAUNCH_DIAGNOSTICS.remove(process.pid());
                        return;
                    }
                } catch (java.net.http.HttpTimeoutException | ConnectException ignored) { }
            }
            Thread.sleep(1000);
        } while (Instant.now().isBefore(deadline));
        throw new SafeFailure(startupDiagnostic(process, true, lastHttpStatus));
    }

    private static String startupDiagnostic(Process process, boolean timeout, int httpStatus) {
        LaunchDiagnostics logs = LAUNCH_DIAGNOSTICS.get(process.pid());
        String stdout = "", stderr = "";
        if (logs != null) {
            try { stdout = logs.stdout().get(2, java.util.concurrent.TimeUnit.SECONDS); }
            catch (Exception ignored) { stdout = "unavailable"; }
            try { stderr = logs.stderr().get(2, java.util.concurrent.TimeUnit.SECONDS); }
            catch (Exception ignored) { stderr = "unavailable"; }
        }
        int exit = process.isAlive() ? -1 : process.exitValue();
        String summary = processFailureSummary("java.exe", "application startup", exit, timeout, stdout, stderr)
                + "; httpStatus=" + httpStatus + ". Raw application output is suppressed.";
        LAUNCH_DIAGNOSTICS.remove(process.pid());
        return summary;
    }

    private static java.util.concurrent.CompletableFuture<String> drainTail(InputStream source) {
        var result = new java.util.concurrent.CompletableFuture<String>();
        Thread.startVirtualThread(() -> {
            byte[] ring = new byte[8192];
            int next = 0, size = 0;
            try (source) {
                byte[] chunk = new byte[2048];
                for (int read; (read = source.read(chunk)) >= 0;) {
                    for (int i = 0; i < read; i++) {
                        ring[next] = chunk[i];
                        next = (next + 1) % ring.length;
                        if (size < ring.length) size++;
                    }
                }
                byte[] tail = new byte[size];
                int start = (next - size + ring.length) % ring.length;
                for (int i = 0; i < size; i++) tail[i] = ring[(start + i) % ring.length];
                result.complete(new String(tail, StandardCharsets.UTF_8));
            } catch (IOException e) { result.completeExceptionally(e); }
        });
        return result;
    }

    private static void stopChild(Process child) {
        child.destroyForcibly();
        try { child.waitFor(10, java.util.concurrent.TimeUnit.SECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static Set<Long> listeners() throws IOException, InterruptedException {
        var pids = new HashSet<Long>();
        for (String line : capture(List.of("netstat.exe", "-ano"), null).lines().toList()) {
            String[] columns = line.trim().split("\\s+");
            if (columns.length == 5 && "TCP".equalsIgnoreCase(columns[0]) && columns[1].endsWith(":8083")
                    && (columns[2].equals("0.0.0.0:0") || columns[2].equals("[::]:0"))) {
                pids.add(Long.parseLong(columns[4]));
            }
        }
        return pids;
    }

    private static String inspect(String format) throws IOException, InterruptedException {
        return docker("inspect", "--type", "container", "--format", format, CONTAINER);
    }

    private static String docker(String... args) throws IOException, InterruptedException {
        return capture(dockerCommand(args), null);
    }

    private static List<String> dockerCommand(String... args) {
        var command = new ArrayList<>(List.of("docker.exe", "--context", CONTEXT));
        command.addAll(List.of(args));
        return command;
    }

    static String capture(List<String> command, String input) throws IOException, InterruptedException {
        return capture(command, input, safeCommandAction(command), Duration.ofSeconds(10));
    }

    static String capture(List<String> command, String input, String action, Duration timeout)
            throws IOException, InterruptedException {
        String tool = Path.of(command.getFirst()).getFileName().toString();
        System.out.printf("診断: %s / %s を実行します%n", stage, action);
        Process process;
        try {
            process = builder(command).start();
        } catch (IOException e) {
            var code = Pattern.compile("error=(\\d+)").matcher(Objects.toString(e.getMessage(), ""));
            throw new SafeFailure(tool + " action=" + action + ": IOException opening process"
                    + (code.find() ? " (Windows error " + code.group(1) + ")" : "") + "; exit unavailable; timeout=no.");
        }
        var stdout = drain(process.getInputStream());
        var stderr = drain(process.getErrorStream());
        String inputError = "";
        try {
            try (var stream = process.getOutputStream()) {
                if (input != null) stream.write(input.getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                inputError = "; IOException writing/closing stdin (pipe closed or unavailable)";
            }
            if (!process.waitFor(timeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)) {
                throw new SafeFailure(processFailureSummary(tool, action, -1, true, "", "") + inputError + ".");
            }
            int code = process.exitValue();
            try {
                String error = stderr.get(2, java.util.concurrent.TimeUnit.SECONDS);
                String output = stdout.get(2, java.util.concurrent.TimeUnit.SECONDS);
                if (code != 0 || !inputError.isEmpty()) {
                    throw new SafeFailure(processFailureSummary(tool, action, code, false, output, error) + inputError + ".");
                }
                return output.strip();
            } catch (java.util.concurrent.TimeoutException e) {
                throw new SafeFailure(processFailureSummary(tool, action, code, true, "", "") + " while collecting process output.");
            } catch (java.util.concurrent.ExecutionException e) {
                throw new SafeFailure(processFailureSummary(tool, action, code, false, "unavailable", "unavailable") + " IOException reading process output.");
            }
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private static String safeCommandAction(List<String> command) {
        String tool = Path.of(command.getFirst()).getFileName().toString();
        if (!tool.equalsIgnoreCase("docker.exe")) return tool;
        List<String> actions = List.of("context", "info", "inspect", "start", "exec", "run", "rm", "volume");
        String primary = command.stream().filter(actions::contains).findFirst().orElse("command");
        if (!primary.equals("exec")) return "docker " + primary;
        String executable = command.stream().filter(value -> Set.of("mysql", "mysqldump", "mysqladmin", "sh").contains(value))
                .findFirst().orElse("process");
        return "docker exec " + executable;
    }

    static String processFailureSummary(String tool, String action, int exit, boolean timeout,
            String stdout, String stderr) {
        return tool + " action=" + action + "; exit=" + exit + "; timeout=" + (timeout ? "yes" : "no")
                + "; stdout=" + (stdout == null || stdout.isBlank() ? "empty" : "nonempty")
                + "; stderr=" + classify(stderr);
    }

    private static java.util.concurrent.CompletableFuture<String> drain(InputStream source) {
        var result = new java.util.concurrent.CompletableFuture<String>();
        Thread.startVirtualThread(() -> {
            try (source) {
                result.complete(new String(source.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                result.completeExceptionally(e);
            }
        });
        return result;
    }

    private static String classify(String stderr) {
        String value = stderr.toLowerCase(Locale.ROOT);
        if (value.isBlank()) return "empty";
        if (value.contains("1045")) return "MySQL authentication rejected (1045)";
        if (value.contains("1049")) return "MySQL database not found (1049)";
        if (value.contains("1064")) return "MySQL SQL syntax error (1064)";
        if (value.contains("1054")) return "MySQL unknown column (1054)";
        if (value.contains("1146")) return "MySQL table not found (1146)";
        if (value.contains("1044")) return "MySQL database access denied (1044)";
        if (value.contains("2002") || value.contains("2003")) return "MySQL connection unavailable (2002/2003)";
        if (value.contains("access is denied") || value.contains("permission denied")) return "access denied";
        if (value.contains("template parsing error") || value.contains("unexpected") && value.contains("template"))
            return "Docker format template parsing error";
        if (value.contains("no such object") || value.contains("no such container")) return "Docker container not found";
        if (value.contains("not running")) return "Docker container is not running";
        if (value.contains("not found") && value.contains("mysql")) return "mysql client not found";
        return "unrecognized diagnostic";
    }

    private static ProcessBuilder builder(List<String> command) {
        var builder = new ProcessBuilder(command).directory(ROOT.toFile());
        builder.environment().keySet().removeIf(key -> key.toUpperCase(Locale.ROOT)
                .matches("^(SPRING_.*|MYSQL_.*|SERVER_.*|JAVA_TOOL_OPTIONS|JDK_JAVA_OPTIONS|_JAVA_OPTIONS|MAVEN_ARGS|MAVEN_OPTS)$"));
        if (command.getFirst().equals("cmd.exe") || command.getFirst().equals(JAVA.toString())) {
            builder.environment().putAll(ENV);
            builder.environment().put("JAVA_HOME", JAVA.getParent().getParent().toString());
        }
        return builder;
    }

    private static boolean blankEnv(String key) {
        return Objects.toString(System.getenv(key), "").isBlank();
    }

    private static void require(boolean condition, String message) throws SafeFailure {
        if (!condition) throw new SafeFailure(message);
    }

    private static String safeMessage(Exception e) {
        return e instanceof SafeFailure ? e.getMessage() : "Tool or system operation failed (" + e.getClass().getSimpleName() + "). Raw output is suppressed.";
    }

    static final class SafeFailure extends IOException {
        SafeFailure(String message) { super(message); }
    }
}
