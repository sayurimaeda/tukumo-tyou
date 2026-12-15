package com.example.tukumo_tyou;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

import org.springframework.stereotype.Component;

/** Only for choosing a new password. Verification uses the original, unmodified input. */
@Component
public final class PasswordPolicy {
    private static final String WORDS = "password passwd passw0rd p@ssword p@ssw0rd passcode passphrase "
            + "admin administrator root user guest welcome letmein changeme default secret sunshine "
            + "qwerty qwertyuiop qwertyui asdfghjk asdfghjkl qwertyuiopasdfghjkl qwerty123 "
            + "qazwsxed qazwsx 1qaz2wsx 1q2w3e4r iloveyou football baseball monkey dragon princess "
            + "abc123 abc12345 abcd1234 1234abcd 12345678 123456789 1234567890 "
            + "tukumo tsukumo tukumo-tyou tsukumo-tyou つくも帖 パスワード ぱすわーど 合言葉";
    private static final Set<String> COMMON = Set.copyOf(Arrays.asList(WORDS.split(" ")));
    private static final String SEQUENCES = "01234567890123456789 abcdefghijklmnopqrstuvwxyz "
            + "qwertyuiop asdfghjkl zxcvbnm,./ 1qaz2wsx3edc4rfv5tgb6yhn7ujm8ik,9ol.0p;/";

    // Share the locally authored examples with the form. No user input is part of these lists.
    public String getCommonWords() { return WORDS; }
    public String getSequences() { return SEQUENCES; }

    static boolean fitsBcrypt(CharSequence value) {
        return value != null && value.length() <= 72
                && value.toString().getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    static String validate(String username, String password, String confirmation) {
        if (!fitsBcrypt(password) || !fitsBcrypt(confirmation)) {
            return "合言葉と確認欄はそれぞれUTF-8で72バイト以下にしてください。";
        }
        int remaining = 8 - password.codePointCount(0, password.length());
        if (remaining > 0) return "合言葉は8文字以上で入力してください。あと" + remaining + "文字必要です。";
        if (!password.equals(confirmation)) return "合言葉の確認が一致しません。";
        String candidate = Normalizer.normalize(password, Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT);
        if (password.equalsIgnoreCase(username) || candidate.equals(username)) {
            return "ログインIDとは異なる合言葉にしてください。";
        }
        if (candidate.isBlank() || weak(candidate)) {
            return "推測されやすい合言葉です。よく使われる言葉や連番、繰り返しを避けてください。";
        }
        return null;
    }

    private static boolean weak(String value) {
        if (COMMON.contains(value) || COMMON.contains(value.replaceAll("[0-9!@#$%&*._+?-]+$", ""))) return true;
        String reverse = new StringBuilder(value).reverse().toString();
        for (String sequence : SEQUENCES.split(" ")) {
            if (sequence.contains(value) || sequence.contains(reverse)) return true;
        }
        int[] points = value.codePoints().toArray();
        for (int size = 1; size <= 4 && size * 2 <= points.length; size++) {
            if (points.length % size != 0) continue;
            int i = size;
            while (i < points.length && points[i] == points[i % size]) i++;
            if (i == points.length) return true;
        }
        return false;
    }
}
