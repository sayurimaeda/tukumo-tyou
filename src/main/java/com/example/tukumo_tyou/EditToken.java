package com.example.tukumo_tyou;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

final class EditToken {
    private EditToken() {}

    static String from(Object... values) {
        StringBuilder snapshot = new StringBuilder();
        for (Object value : values) {
            if (value == null) snapshot.append("-1:");
            else {
                String text = value.toString();
                snapshot.append(text.length()).append(':').append(text);
            }
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(snapshot.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
