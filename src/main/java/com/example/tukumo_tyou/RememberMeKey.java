package com.example.tukumo_tyou;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Stable signing key for persistent-login cookies across application restarts. */
final class RememberMeKey {
    private static final SecureRandom RANDOM = new SecureRandom();

    private RememberMeKey() {}

    static String load() {
        String configured = System.getenv("APP_AUTH_REMEMBER_KEY");
        if (configured != null && !configured.isBlank()) return validate(configured.strip());
        String local = System.getenv("LOCALAPPDATA");
        Path directory = local == null || local.isBlank()
                ? Path.of(System.getProperty("user.home"), ".config", "tsukumo")
                : Path.of(local, "Tsukumo");
        return load(directory.resolve("remember-me.key"));
    }

    static String load(Path file) {
        try {
            Files.createDirectories(file.getParent());
            if (!Files.exists(file)) {
                byte[] bytes = new byte[32];
                RANDOM.nextBytes(bytes);
                try {
                    Files.writeString(file, HexFormat.of().formatHex(bytes), StandardOpenOption.CREATE_NEW,
                            StandardOpenOption.WRITE);
                } catch (java.nio.file.FileAlreadyExistsException ignored) {
                    // Another application instance created the same per-user key first.
                }
            }
            try {
                Files.setPosixFilePermissions(file, java.util.EnumSet.of(
                        java.nio.file.attribute.PosixFilePermission.OWNER_READ,
                        java.nio.file.attribute.PosixFilePermission.OWNER_WRITE));
            } catch (UnsupportedOperationException ignored) {
                // Windows user profile ACLs provide the per-user boundary.
            }
            return validate(Files.readString(file).strip());
        } catch (IOException e) {
            throw new IllegalStateException("Persistent login key is unavailable", e);
        }
    }

    private static String validate(String key) {
        if (key.length() < 32) throw new IllegalStateException("Persistent login key must be at least 32 characters");
        return key;
    }
}
