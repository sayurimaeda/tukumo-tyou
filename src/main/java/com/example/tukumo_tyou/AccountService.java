package com.example.tukumo_tyou;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!portfolio")
class AccountService implements UserDetailsService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;

    AccountService(JdbcTemplate jdbc, PasswordEncoder passwords) {
        this.jdbc = jdbc;
        this.passwords = passwords;
    }

    @Override
    public AccountScope.Principal loadUserByUsername(String username) {
        return jdbc.query("""
                SELECT user_id, username, password_hash, enabled, auth_version FROM app_users WHERE username = ?
                """, (rs, n) -> new AccountScope.Principal(rs.getLong("user_id"), rs.getString("username"),
                rs.getString("password_hash"), rs.getBoolean("enabled"), rs.getLong("auth_version")), normalize(username))
                .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Account not found"));
    }

    boolean isCurrent(AccountScope.Principal account) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM app_users WHERE user_id = ? AND enabled = TRUE AND auth_version = ?)
                """, Boolean.class, account.id(), account.authVersion()));
    }

    @Transactional
    public String register(String username, String displayName, String password, String confirmation) {
        String key = normalize(username);
        String name = displayName.strip();
        if ("portfolio_demo".equals(key)) return "この利用者名は使用できません。";
        if (!key.matches("[a-z0-9][a-z0-9_.-]{2,31}")) return "利用者名は半角英数字で始め、3〜32文字で入力してください。";
        if (name.isBlank() || name.length() > 60 || name.chars().anyMatch(Character::isISOControl)) {
            return "表示名は1〜60文字で入力してください。";
        }
        if (password.codePointCount(0, password.length()) < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72
                || password.isBlank() || password.equalsIgnoreCase(key)) {
            return "パスワードは利用者名と異なる12文字以上、UTF-8で72バイト以下にしてください。";
        }
        if (!password.equals(confirmation)) return "パスワードの確認が一致しません。";
        try {
            jdbc.update("INSERT INTO app_users (username, display_name, password_hash) VALUES (?, ?, ?)",
                    key, name, passwords.encode(password));
        } catch (DuplicateKeyException ignored) {
            return "この利用者名は使用できません。";
        }
        jdbc.update("INSERT INTO app_settings (owner_id) SELECT user_id FROM app_users WHERE username = ?", key);
        return null;
    }

    static String normalize(String username) { return username.strip().toLowerCase(Locale.ROOT); }
}
