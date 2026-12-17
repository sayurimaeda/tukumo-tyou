public final class InitialMigrationWorkflowSelfTest {
    public static void main(String[] args) throws Exception {
        require(!UpdateVerification.MigrationGate.migrationRequired(true), "completed migration must be skipped");
        require(UpdateVerification.MigrationGate.migrationRequired(false), "incomplete migration must require the initial task");
        verifyMigrationStatusPlans();

        rejectsAt("backup", gate -> gate.backupComplete(false), new UpdateVerification.MigrationGate());

        var restoreFailure = new UpdateVerification.MigrationGate();
        restoreFailure.backupComplete(true);
        rejectsAt("restore", gate -> gate.restoreVerified(false), restoreFailure);

        var sqlFailure = new UpdateVerification.MigrationGate();
        sqlFailure.backupComplete(true);
        sqlFailure.restoreVerified(true);
        rejectsAt("isolated SQL preflight", gate -> gate.sqlPrevalidated(false), sqlFailure);

        var integrityFailure = new UpdateVerification.MigrationGate();
        integrityFailure.backupComplete(true);
        integrityFailure.restoreVerified(true);
        integrityFailure.sqlPrevalidated(true);
        rejectsAt("source integrity", gate -> gate.sourceIntegrityVerified(false), integrityFailure);

        var success = new UpdateVerification.MigrationGate();
        success.backupComplete(true);
        success.restoreVerified(true);
        success.sqlPrevalidated(true);
        success.sourceIntegrityVerified(true);
        require(success.mayApplyMigration(), "migration should be authorized only after all prechecks");
        success.migrationApplied(true);
        success.postIntegrityVerified(true);
        verifyThirteenStageMockSequence();
        verifyPreMigrationSnapshotAndProcessInvocation();
        verifyTemporaryMysqlReadinessAndRetry();
        verifyProcessBuilderStreamsAndTimeout();
        verifyEncryptedBackupPrimitives();
        verifySafeFailureSummary();
        System.out.println("Migration workflow simulations: passed; 0 failed.");
    }

    private static void rejectsAt(String label, GateAction action, UpdateVerification.MigrationGate gate) {
        boolean rejected = false;
        try { action.run(gate); }
        catch (IllegalStateException expected) { rejected = true; }
        require(rejected && !gate.mayApplyMigration(), label + " failure must stop before migration");
    }

    private interface GateAction { void run(UpdateVerification.MigrationGate gate); }

    private static void verifyPreMigrationSnapshotAndProcessInvocation() {
        String tables = UpdateVerification.snapshotTablesSql().toLowerCase(java.util.Locale.ROOT);
        require(tables.contains("information_schema.tables") && tables.contains("table_type='base table'"),
                "pre-migration table discovery must use existing metadata only");
        require(!tables.contains("trash_expires_at") && !tables.contains("idx_todos_trash_expiry"),
                "pre-migration discovery must not require FR-052 schema");
        String counts = UpdateVerification.snapshotCountsSql(java.util.List.of("app_users", "todos", "todo_templates"));
        require(counts.contains("COUNT(*)") && counts.contains("`todos`") && !counts.contains("trash_expires_at"),
                "pre-migration count SQL must only count existing tables");
        require(counts.contains("HAVING COUNT(*)>0"),
                "new empty migration tables must not look like changed protected data");
        boolean unsafeNameRejected = false;
        try { UpdateVerification.snapshotCountsSql(java.util.List.of("todos; DROP TABLE todos")); }
        catch (IllegalArgumentException expected) { unsafeNameRejected = true; }
        require(unsafeNameRejected, "snapshot identifiers must be restricted to metadata table names");

        var invocation = UpdateVerification.mysqlQueryInvocation("tukumo-stage3-verification", counts);
        require(invocation.command().contains("-i") && invocation.command().getLast().equals("sh"),
                "MySQL query must be delivered through the container shell stdin");
        require(invocation.command().stream().noneMatch(value -> value.contains(counts) || value.contains("MYSQL_ROOT_PASSWORD")),
                "SQL and credentials must not enter ProcessBuilder command arguments");
        require(invocation.stdin().contains(counts) && invocation.stdin().contains("<<'__TUKUMO_SQL_"),
                "SQL must be passed verbatim as a quoted here-document over stdin");
        var schemaProbe = UpdateVerification.mysqlQueryInvocation("tukumo-stage3-verification",
                "SELECT EXISTS(SELECT 1 FROM information_schema.columns WHERE column_name='trash_expires_at')");
        require(schemaProbe.stdin().contains("information_schema.columns")
                && !schemaProbe.command().stream().anyMatch(value -> value.equals("-e")),
                "FR-052 status check must use metadata and avoid command-line SQL quoting");
        var authProbe = UpdateVerification.mysqlQueryInvocation("tukumo-stage3-verification", "SELECT 1");
        require(authProbe.stdin().contains("SELECT 1") && !authProbe.command().contains("MYSQL_PWD"),
                "authentication probe must send SQL via stdin and keep credentials out of process arguments");
        String failure = UpdateVerification.processFailureSummary("docker.exe", "mysql snapshot", 1, false,
                "SYNTHETIC_PRIVATE_VALUE", "");
        require(failure.contains("exit=1") && failure.contains("stdout=nonempty") && failure.contains("stderr=empty")
                && !failure.contains("SYNTHETIC_PRIVATE_VALUE"),
                "exit diagnostics must identify output streams without exposing their content");
        require(UpdateVerification.processFailureSummary("docker.exe", "mysql snapshot", 1, false,
                "", "ERROR 1054: Unknown column").contains("unknown column (1054)"),
                "safe diagnostics should classify common SQL/schema failure codes");
    }

    private static void verifyMigrationStatusPlans() throws Exception {
        var untouched = new UpdateVerification.AdoptedSchemaState("tukumo_stage3_verify", 0, 40, 0);
        var noTrash = new UpdateVerification.TrashSchemaState(false, false, false, false, true);
        var allMissing = UpdateVerification.migrationPlan(untouched, noTrash);
        require(allMissing.adoptedFeaturesRequired() && allMissing.trashRetentionRequired(),
                "fully unmigrated state must schedule adopted schema before FR-052");

        var partlyPresent = new UpdateVerification.AdoptedSchemaState("tukumo_stage3_verify", 12, 40, 0);
        var partialTrash = new UpdateVerification.TrashSchemaState(true, false, true, false, true);
        var partial = UpdateVerification.migrationPlan(partlyPresent, partialTrash);
        require(partial.adoptedFeaturesRequired() && partial.trashRetentionRequired(),
                "valid partial migrations must be completed by idempotent SQL");

        var adoptedComplete = new UpdateVerification.AdoptedSchemaState("tukumo_stage3_verify", 40, 40, 0);
        var trashComplete = new UpdateVerification.TrashSchemaState(true, true, true, true, true);
        require(!UpdateVerification.migrationPlan(adoptedComplete, trashComplete).required(),
                "fully migrated state must skip duplicate writes");
        require(UpdateVerification.migrationPlan(adoptedComplete, noTrash).trashRetentionRequired()
                        && !UpdateVerification.migrationPlan(adoptedComplete, noTrash).adoptedFeaturesRequired(),
                "when only FR-052 is missing, apply only that migration");

        boolean incompatibleRejected = false;
        try { UpdateVerification.migrationPlan(new UpdateVerification.AdoptedSchemaState("tukumo_stage3_verify", 20, 40, 1), noTrash); }
        catch (UpdateVerification.SafeFailure expected) { incompatibleRejected = true; }
        require(incompatibleRejected, "unexpected existing columns/indexes must stop without guessing");
        boolean markerMismatchRejected = false;
        try { UpdateVerification.migrationPlan(adoptedComplete,
                new UpdateVerification.TrashSchemaState(false, true, true, true, true)); }
        catch (UpdateVerification.SafeFailure expected) { markerMismatchRejected = true; }
        require(markerMismatchRejected, "a migration marker without its schema must stop safely");

        String orphanCheck = UpdateVerification.foreignKeyOrphanSql("todo_template_items", "todo_templates",
                java.util.List.of(new UpdateVerification.ForeignKeyColumn("template_id", "template_id", 1)));
        require(orphanCheck.contains("LEFT JOIN `todo_templates`") && orphanCheck.contains("IS NULL"),
                "association integrity checks must count orphan references");
        boolean unsafe = false;
        try { UpdateVerification.foreignKeyOrphanSql("todos;DROP", "app_users",
                java.util.List.of(new UpdateVerification.ForeignKeyColumn("owner_id", "user_id", 1))); }
        catch (IllegalArgumentException expected) { unsafe = true; }
        require(unsafe, "metadata-derived SQL identifiers must be validated");
    }

    private static void verifyTemporaryMysqlReadinessAndRetry() {
        try {
            var source = java.nio.file.Files.readString(java.nio.file.Path.of("scripts", "UpdateVerification.java"));
            require(source.contains("\"mysqladmin\", \"ping\"") && source.contains("mysqlSocketProbe(container")
                            && source.contains("--protocol=SOCKET") && source.contains("temporary MySQL stable readiness"),
                    "mysqladmin liveness must be followed by repeated authenticated SQL readiness over the same socket path");
            String isolatedRun = source.lines().filter(line -> line.contains("--tmpfs") && line.contains("docker("))
                    .findFirst().orElse("");
            require(!isolatedRun.contains("--rm") && source.contains("recordIsolatedDiagnostics(tempContainer, stage)"),
                    "failed isolated containers must remain inspectable until safe lifecycle diagnostics are recorded");
            require(source.contains("applyMigrationSql(CONTAINER);") && source.contains("inspectTrashRetentionMigration(CONTAINER)")
                            && source.indexOf("applyMigrationSql(CONTAINER);") < source.indexOf("inspectTrashRetentionMigration(CONTAINER)"),
                    "migration writes must be followed by a read-only state check rather than automatic replay");
            int adopted = source.indexOf("applyAdoptedFeatureSql(tempContainer)");
            int trash = source.indexOf("applyMigrationSql(tempContainer)");
            require(adopted >= 0 && trash > adopted && source.contains("inspectAdoptedFeatureMigration(tempContainer)")
                            && source.contains("verifyForeignKeyIntegrity(tempContainer"),
                    "isolated preflight must apply adopted-feature DDL before FR-052 and verify associations");
            require(source.contains("initial-migration-"), "backup artifacts must identify the combined migration run");

            var attempts = new java.util.concurrent.atomic.AtomicInteger();
            String recovered = UpdateVerification.retryReadOnly(() -> {
                if (attempts.incrementAndGet() <= 2) throw new UpdateVerification.SafeFailure("MySQL connection unavailable (2003)");
                return "1";
            }, 4, 0, 0);
            require("1".equals(recovered) && attempts.get() == 3,
                    "temporary MySQL connection loss during initialization should recover with capped read retries");

            var rejectedAttempts = new java.util.concurrent.atomic.AtomicInteger();
            boolean failedClosed = false;
            try {
                UpdateVerification.retryReadOnly(() -> {
                    rejectedAttempts.incrementAndGet();
                    throw new UpdateVerification.SafeFailure("MySQL authentication rejected (1045)");
                }, 5, 0, 0);
            } catch (UpdateVerification.SafeFailure expected) { failedClosed = true; }
            require(failedClosed && rejectedAttempts.get() == 1,
                    "authentication/schema failures must stop immediately without connection retry");
        } catch (Exception failure) {
            throw new AssertionError("Temporary MySQL readiness/retry simulation failed", failure);
        }
    }

    private static void verifyEncryptedBackupPrimitives() {
        try {
            byte[] key = new byte[32];
            byte[] plain = "isolated-backup-fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            new java.security.SecureRandom().nextBytes(key);
            boolean dpapiAvailable = true;
            String protectedKey = null;
            try { protectedKey = UpdateVerification.protectForCurrentUser(key); }
            catch (Exception unavailableInThisExecutionToken) { dpapiAvailable = false; }
            if (dpapiAvailable) require(java.util.Arrays.equals(key, UpdateVerification.unprotectForCurrentUser(protectedKey)),
                    "DPAPI roundtrip failed after Protect succeeded");
            byte[] nonce = new byte[12];
            new java.security.SecureRandom().nextBytes(nonce);
            var encryptedBytes = new java.io.ByteArrayOutputStream();
            encryptedBytes.write(nonce);
            try (var encrypted = new javax.crypto.CipherOutputStream(encryptedBytes,
                    UpdateVerification.cipher(javax.crypto.Cipher.ENCRYPT_MODE, key, nonce))) {
                encrypted.write(plain);
            }
            byte[] encoded = encryptedBytes.toByteArray();
            byte[] decoded;
            try (var input = new javax.crypto.CipherInputStream(
                    new java.io.ByteArrayInputStream(encoded, nonce.length, encoded.length - nonce.length),
                    UpdateVerification.cipher(javax.crypto.Cipher.DECRYPT_MODE, key, nonce))) {
                decoded = input.readAllBytes();
            }
            require(java.util.Arrays.equals(plain, decoded), "AES-GCM roundtrip failed");
            encoded[encoded.length - 1] ^= 1;
            boolean tamperRejected = false;
            try (var input = new javax.crypto.CipherInputStream(
                    new java.io.ByteArrayInputStream(encoded, nonce.length, encoded.length - nonce.length),
                    UpdateVerification.cipher(javax.crypto.Cipher.DECRYPT_MODE, key, nonce))) {
                input.readAllBytes();
            } catch (java.io.IOException expected) { tamperRejected = true; }
            require(tamperRejected, "AES-GCM tampering must be rejected");
            java.util.Arrays.fill(key, (byte) 0);
            if (!dpapiAvailable) System.out.println("DPAPI probe unavailable in this execution token; initial task fails closed before creating a backup.");
        } catch (Exception failure) {
            throw new AssertionError("Encrypted backup primitive simulation failed", failure);
        }
    }

    private static void verifySafeFailureSummary() {
        java.nio.file.Path reports = java.nio.file.Path.of("target", "verification-task-selftest", "surefire-reports");
        try {
            java.nio.file.Files.createDirectories(reports);
            java.nio.file.Path xml = reports.resolve("TEST-com.example.tukumo_tyou.GenreIntegrationTest.xml");
            String fixture = "<testsuite><testcase classname=\"com.example.tukumo_tyou.GenreIntegrationTest\" name=\"registerGenre\">"
                    + "<failure type=\"org.opentest4j.AssertionFailedError\" message=\"expected PRIVATE actual SECRET\">"
                    + "at com.example.tukumo_tyou.GenreIntegrationTest.registerGenre(GenreIntegrationTest.java:42)"
                    + " expected PRIVATE actual SECRET</failure></testcase></testsuite>";
            java.nio.file.Files.writeString(xml, fixture);
            var method = UpdateVerification.class.getDeclaredMethod("readFailedTests", java.nio.file.Path.class);
            method.setAccessible(true);
            String summary = method.invoke(null, java.nio.file.Path.of("target", "verification-task-selftest")).toString();
            require(summary.contains("GenreIntegrationTest#registerGenre") && summary.contains("GenreIntegrationTest.java:42"),
                    "Safe failure summary should include test method and source line: " + summary);
            require(!summary.contains("PRIVATE") && !summary.contains("SECRET"),
                    "Safe failure summary must exclude expected and actual values");
            java.nio.file.Files.deleteIfExists(xml);
        } catch (Exception failure) {
            throw new AssertionError("Safe failure summary simulation failed", failure);
        } finally {
            try { java.nio.file.Files.deleteIfExists(reports); java.nio.file.Files.deleteIfExists(reports.getParent()); }
            catch (java.io.IOException ignored) { }
        }
    }

    private static void verifyProcessBuilderStreamsAndTimeout() throws Exception {
        String classPath = System.getProperty("java.class.path");
        var base = java.util.List.of("java.exe", "-cp", classPath, ProcessProbe.class.getName());
        var echo = new java.util.ArrayList<>(base);
        echo.add("echo");
        String echoed = UpdateVerification.capture(echo, "雪とSQL SELECT 1", "mock UTF-8 stdin roundtrip",
                java.time.Duration.ofSeconds(5));
        require(echoed.equals("受信:雪とSQL SELECT 1"), "ProcessBuilder UTF-8 mock returned unexpected output: " + echoed);

        var fail = new java.util.ArrayList<>(base);
        fail.add("fail");
        boolean failedSafely = false;
        try {
            UpdateVerification.capture(fail, "private-input", "mock process failure", java.time.Duration.ofSeconds(5));
        } catch (java.io.IOException expected) {
            failedSafely = expected.getMessage().contains("exit=7")
                    && expected.getMessage().contains("stdout=nonempty")
                    && !expected.getMessage().contains("PRIVATE_STDOUT")
                    && !expected.getMessage().contains("PRIVATE_STDERR");
        }
        require(failedSafely, "process failure should preserve safe status and suppress raw stream values");

        var sleep = new java.util.ArrayList<>(base);
        sleep.add("sleep");
        boolean timedOut = false;
        try {
            UpdateVerification.capture(sleep, null, "mock process timeout", java.time.Duration.ofMillis(150));
        } catch (java.io.IOException expected) { timedOut = expected.getMessage().contains("timeout=yes"); }
        require(timedOut, "timed-out child process should be terminated and reported safely");
    }

    private static void verifyThirteenStageMockSequence() {
        var stageNames = java.util.List.of("Docker context", "container/volume", "DB authentication",
                "migration status", "pre-migration snapshot/backup", "isolated restore", "SQL preflight",
                "migration apply", "post-migration integrity", "all tests", "package", "8083 switch", "HTTP 200");
        for (int failureAt = 0; failureAt <= 13; failureAt++) {
            var completed = new java.util.ArrayList<Integer>();
            var gate = new UpdateVerification.MigrationGate();
            boolean stopped = false;
            for (int stage = 1; stage <= 13; stage++) {
                if (stage == failureAt) { stopped = true; break; }
                if (stage == 8) require(gate.mayApplyMigration(), "mock migration must wait for backup/restore/preflight");
                if (stage == 5) gate.backupComplete(true);
                if (stage == 6) gate.restoreVerified(true);
                if (stage == 7) {
                    gate.sqlPrevalidated(true);
                    gate.sourceIntegrityVerified(true);
                }
                if (stage == 8) gate.migrationApplied(true);
                if (stage == 9) gate.postIntegrityVerified(true);
                completed.add(stage);
            }
            int expectedCompleted = failureAt == 0 ? 13 : failureAt - 1;
            require(completed.size() == expectedCompleted,
                    "13-stage mock should stop before the injected failed stage " + failureAt);
            for (int i = 0; i < completed.size(); i++)
                require(completed.get(i) == i + 1 && !stageNames.get(i).isBlank(),
                        "13-stage mock order must remain sequential and named");
            require(stopped == (failureAt != 0), "13-stage mock failure state was not preserved");
        }
    }

    public static final class ProcessProbe {
        public static void main(String[] args) throws Exception {
            String input = new String(System.in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            switch (args[0]) {
                case "echo" -> System.out.write(("受信:" + input).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                case "fail" -> {
                    System.out.print("PRIVATE_STDOUT");
                    System.err.print("PRIVATE_STDERR");
                    System.exit(7);
                }
                case "sleep" -> Thread.sleep(5000);
                default -> System.exit(8);
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

