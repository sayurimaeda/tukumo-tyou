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
    private static String stage = "workspace check";

    public static void main(String[] args) {
        try {
            Files.createDirectories(WORK);
            try (var channel = java.nio.channels.FileChannel.open(WORK.resolve("update.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE); var lock = channel.tryLock()) {
                require(lock != null, "An update is already running.");
                update();
            }
        } catch (Exception e) {
            System.err.println("Stopped at " + stage + ": " + safeMessage(e));
            System.exit(1);
        }
    }

    private static void update() throws Exception {
        stage = "Docker context and Engine";
        System.out.println("[1/5] " + stage);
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

        System.out.println("[2/5] verification container and MySQL");
        stage = "docker inspect: container mounts";
        var mounts = inspect("{{range .Mounts}}{{println .Destination .Type .Name}}{{end}}").lines()
                .filter(line -> line.startsWith("/var/lib/mysql ")).toList();
        stage = "verification volume match";
        require(mounts.equals(List.of("/var/lib/mysql volume " + VOLUME)), "The verification data volume does not match.");
        stage = "docker inspect: published ports";
        String bindings = inspect(
                "{{range $port, $bindings := .HostConfig.PortBindings}}{{range $bindings}}{{println $port .HostIp .HostPort}}{{end}}{{end}}");
        stage = "verification port match";
        require("3306/tcp 127.0.0.1 33383".equals(bindings),
                "Expected only the loopback binding 127.0.0.1:33383.");
        stage = "docker inspect: container status";
        String status = inspect("{{.State.Status}}");
        if (Set.of("created", "exited").contains(status)) {
            stage = "docker start: existing verification container";
            docker("start", CONTAINER);
        }
        else require("running".equals(status), "The verification container is neither stopped nor running.");

        stage = "docker inspect: registered verification settings";
        var entries = inspect("{{range .Config.Env}}{{println .}}{{end}}END").lines()
                .filter(value -> value.startsWith("MYSQL_ROOT_PASSWORD=")).toList();
        require(entries.size() == 1 && entries.getFirst().length() > "MYSQL_ROOT_PASSWORD=".length(),
                "Registered verification credential missing.");
        ENV.put("MYSQL_ROOT_PASSWORD", entries.getFirst().substring("MYSQL_ROOT_PASSWORD=".length()));
        ENV.put("SPRING_DATASOURCE_PASSWORD", ENV.get("MYSQL_ROOT_PASSWORD"));
        ENV.put("SPRING_DATASOURCE_USERNAME", "root");
        ENV.put("SPRING_DATASOURCE_URL", DB);
        ENV.put("SPRING_AI_MCP_SERVER_ENABLED", "false");
        ENV.put("SERVER_ADDRESS", "127.0.0.1");
        ENV.put("SERVER_PORT", "8083");
        awaitDatabase();

        stage = "all tests and isolated Maven package";
        System.out.println("[3/5] " + stage);
        Path run = WORK.resolve(UUID.randomUUID().toString().replace("-", ""));
        Path jar = build(run);

        stage = "8083 ownership and replacement";
        System.out.println("[4/5] " + stage);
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
            stage = "new app startup";
            System.out.println("[5/5] " + stage);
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
                    "-DdisableXmlReport=true", "package");
            Process process = builder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            var output = new java.util.concurrent.FutureTask<>(() -> readMavenOutput(process));
            Thread.startVirtualThread(output);
            try {
                if (!process.waitFor(30, java.util.concurrent.TimeUnit.MINUTES)) {
                    throw new SafeFailure("Maven timed out after 30 minutes; no exit code available.");
                }
                int exit = process.exitValue();
                System.out.println("Maven exit code: " + exit);
                MavenResult result = output.get(5, java.util.concurrent.TimeUnit.SECONDS);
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

    private record MavenResult(String phase, boolean success, int tests, int failures, int errors, int skipped) {
        boolean allTestsPassed() { return tests > 0 && failures == 0 && errors == 0 && skipped == 0; }

        String diagnosis(int exit, boolean jarExists) {
            if (failures > 0 || errors > 0 || skipped > 0)
                return "tests=" + tests + ", failures=" + failures + ", errors=" + errors + ", skipped=" + skipped;
            if (exit != 0) return "Maven did not complete successfully.";
            if (!success || !allTestsPassed()) return "Missing BUILD SUCCESS or full-test totals.";
            return jarExists ? "Unexpected result." : "The isolated output is missing the expected JAR.";
        }
    }

    private static MavenResult readMavenOutput(Process process) throws IOException {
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
        return new MavenResult(phase, success, tests, failures, errors, skipped);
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
        String probe = "export MYSQL_PWD=\"$MYSQL_ROOT_PASSWORD\"\n"
                + "mysql -uroot --database=tukumo_stage3_verify --batch --skip-column-names -e 'SELECT 1'\n";
        Instant deadline = Instant.now().plusSeconds(40);
        SafeFailure last = new SafeFailure("TCP 127.0.0.1:33383 did not accept a connection.");
        do {
            stage = "TCP verification port 33383";
            try (var socket = new Socket()) {
                socket.connect(new InetSocketAddress("127.0.0.1", 33383), 1000);
            } catch (IOException failure) {
                last = new SafeFailure(failure instanceof SocketTimeoutException
                        ? "TCP connection timed out." : "TCP connection failed or was refused.");
                Thread.sleep(1000);
                continue;
            }
            stage = "docker exec: MySQL SELECT 1";
            try {
                require("1".equals(capture(dockerCommand("exec", "-i", CONTAINER, "sh"), probe)),
                        "docker.exe exited 0, but MySQL stdout did not match the expected SELECT 1 result.");
                return;
            } catch (SafeFailure failure) {
                last = failure;
            }
            Thread.sleep(1000);
        } while (Instant.now().isBefore(deadline));
        throw new SafeFailure("Readiness deadline exceeded. Last attempt: " + last.getMessage());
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
        return builder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }

    private static void confirm(Process process, Path jar) throws Exception {
        Instant deadline = Instant.now().plusSeconds(90);
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:8083/login")).timeout(Duration.ofSeconds(3)).build();
        do {
            require(process.isAlive(), "Java exited before startup completed.");
            var ports = listeners();
            require(ports.isEmpty() || ports.equals(Set.of(process.pid())), "A different process acquired 8083.");
            if (!ports.isEmpty()) {
                try {
                    if (HTTP.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200) {
                        var state = new Properties();
                        state.setProperty("pid", Long.toString(process.pid()));
                        state.setProperty("started", process.info().startInstant().orElseThrow().toString());
                        state.setProperty("jar", jar.toString());
                        Path pending = Files.createTempFile(WORK, "active-", ".tmp");
                        try {
                            try (var writer = Files.newBufferedWriter(pending)) { state.store(writer, null); }
                            Files.move(pending, STATE, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                        } finally { Files.deleteIfExists(pending); }
                        return;
                    }
                } catch (java.net.http.HttpTimeoutException | ConnectException ignored) { }
            }
            Thread.sleep(1000);
        } while (Instant.now().isBefore(deadline));
        throw new SafeFailure("Timed out waiting for /login on 8083.");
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

    private static String capture(List<String> command, String input) throws IOException, InterruptedException {
        String tool = Path.of(command.getFirst()).getFileName().toString();
        Process process;
        try {
            process = builder(command).start();
        } catch (IOException e) {
            var code = Pattern.compile("error=(\\d+)").matcher(Objects.toString(e.getMessage(), ""));
            throw new SafeFailure(tool + ": IOException opening process"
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
            if (!process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) {
                throw new SafeFailure(tool + ": command timed out; exit unavailable; timeout=yes" + inputError + ".");
            }
            int code = process.exitValue();
            try {
                String error = stderr.get(2, java.util.concurrent.TimeUnit.SECONDS);
                String output = stdout.get(2, java.util.concurrent.TimeUnit.SECONDS);
                if (code != 0 || !inputError.isEmpty()) {
                    throw new SafeFailure(tool + ": exit=" + code + "; timeout=no; stderr=" + classify(error) + inputError + ".");
                }
                return output.strip();
            } catch (java.util.concurrent.TimeoutException e) {
                throw new SafeFailure(tool + ": exit=" + code + "; timeout=yes while collecting process output.");
            } catch (java.util.concurrent.ExecutionException e) {
                throw new SafeFailure(tool + ": exit=" + code + "; timeout=no; IOException reading process output.");
            }
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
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

    private static final class SafeFailure extends IOException {
        SafeFailure(String message) { super(message); }
    }
}
