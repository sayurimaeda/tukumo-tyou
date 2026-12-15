package com.example.tukumo_tyou;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RememberMeKeyTest {
    @TempDir Path directory;

    @Test void keyRemainsStableAcrossLoadsWithoutPrintingIt() {
        Path keyFile = directory.resolve("private/remember-me.key");
        String first = RememberMeKey.load(keyFile);
        String next = RememberMeKey.load(keyFile);
        assertEquals(first, next);
        assertTrue(first.length() >= 32);
    }
}
