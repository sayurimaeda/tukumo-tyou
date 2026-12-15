package com.example.tukumo_tyou;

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
    @org.springframework.beans.factory.annotation.Value("${spring.datasource.url:}")
    private String databaseUrl;

    boolean deletionAvailable() {
        return databaseUrl.split("\\?", 2)[0].equals("jdbc:mysql://127.0.0.1:33383/tukumo_stage3_verify");
    }

    @Transactional
    public boolean deleteCurrent(AccountScope.Principal principal, String currentPassword) {
        long owner = AccountScope.id();
        if (!deletionAvailable() || principal.id() != owner || currentPassword.isBlank()
                || !PasswordPolicy.fitsBcrypt(currentPassword)
                || !"tukumo_stage3_verify".equals(jdbc.queryForObject("SELECT DATABASE()", String.class))) {
            return false;
        }
        String hash = jdbc.query("""
                SELECT password_hash FROM app_users
                WHERE user_id=? AND auth_version=? AND enabled=TRUE FOR UPDATE
                """, (rs, row) -> rs.getString(1), owner, principal.authVersion()).stream().findFirst().orElse(null);
        if (hash == null || !passwords.matches(currentPassword, hash)) return false;

        // Only these four owner references lack ON DELETE CASCADE in the verification schema.
        jdbc.update("DELETE FROM notice_history WHERE owner_id=?", owner);
        jdbc.update("DELETE FROM todo_templates WHERE owner_id=?", owner);
        jdbc.update("DELETE FROM todos WHERE owner_id=?", owner);
        jdbc.update("DELETE FROM app_settings WHERE owner_id=?", owner);
        if (jdbc.update("DELETE FROM app_users WHERE user_id=? AND auth_version=?", owner, principal.authVersion()) != 1) {
            throw new IllegalStateException("Account changed during deletion");
        }
        return true;
    }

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
        return register(username, "", displayName, password, confirmation);
    }

    @Transactional
    public String register(String username, String affiliation, String displayName, String password, String confirmation) {
        String key = normalize(username);
        if ("portfolio_demo".equals(key)) return "このログインIDは使用できません。";
        if (!key.matches("[a-z0-9][a-z0-9_.-]{2,31}")) return "ログインIDは半角英数字で始め、3〜32文字で入力してください。";
        String error = profileError(affiliation, displayName);
        if (error != null) return error;
        error = PasswordPolicy.validate(key, password, confirmation);
        if (error != null) return error;
        try {
            jdbc.update("INSERT INTO app_users (username, affiliation, display_name, password_hash) VALUES (?, ?, ?, ?)",
                    key, optionalAffiliation(affiliation), displayName.strip(), passwords.encode(password));
        } catch (DuplicateKeyException ignored) {
            return "このログインIDは使用できません。";
        }
        jdbc.update("INSERT INTO app_settings (owner_id) SELECT user_id FROM app_users WHERE username = ?", key);
        return null;
    }

    static String normalize(String username) { return username.strip().toLowerCase(Locale.ROOT); }

    record ProfileDetails(String affiliation, String displayName) {}

    ProfileDetails currentProfile() {
        return jdbc.queryForObject("SELECT affiliation, display_name FROM app_users WHERE user_id=? AND enabled=TRUE",
                (rs, n) -> new ProfileDetails(rs.getString("affiliation"), rs.getString("display_name")), AccountScope.id());
    }

    private static String optionalAffiliation(String value) {
        return value.isBlank() ? null : value.strip();
    }

    private static String profileError(String affiliation, String displayName) {
        if (affiliation.strip().length() > 120 || affiliation.chars().anyMatch(Character::isISOControl)) {
            return "契約者名（所属）は改行を含めず、120文字以内で入力してください。";
        }
        if (displayName.isBlank() || displayName.strip().length() > 60 || displayName.chars().anyMatch(Character::isISOControl)) {
            return "呼び名は改行を含めず、1〜60文字で入力してください。";
        }
        return null;
    }

    @Transactional
    public String changeProfile(String affiliation, String displayName, String currentPassword) {
        String error = profileError(affiliation, displayName);
        if (error != null) return error;
        long id = AccountScope.id();
        String hash = jdbc.queryForObject("SELECT password_hash FROM app_users WHERE user_id=? AND enabled=TRUE",
                String.class, id);
        if (currentPassword.isBlank() || !PasswordPolicy.fitsBcrypt(currentPassword)
                || !passwords.matches(currentPassword, hash)) return "現在の合言葉を確認してください。";
        int updated = jdbc.update("""
                UPDATE app_users SET affiliation=?, display_name=?
                WHERE user_id=? AND enabled=TRUE AND BINARY password_hash=BINARY ?
                """, optionalAffiliation(affiliation), displayName.strip(), id, hash);
        return updated == 1 ? null : "登録情報を確認できませんでした。もう一度ログインしてください。";
    }

    @Transactional
    String changePassword(long userId, String currentPassword, String newPassword, String confirmation) {
        var account = jdbc.query("SELECT username,password_hash FROM app_users WHERE user_id=? AND enabled=TRUE",
                (rs, n) -> new String[]{rs.getString("username"), rs.getString("password_hash")}, userId)
                .stream().findFirst().orElse(null);
        if (account == null || !PasswordPolicy.fitsBcrypt(currentPassword)
                || !passwords.matches(currentPassword, account[1])) return "現在の合言葉を確認してください。";
        String error = PasswordPolicy.validate(account[0], newPassword, confirmation);
        if (error != null) return error;
        int updated = jdbc.update("""
                UPDATE app_users SET password_hash=?,auth_version=auth_version+1
                WHERE user_id=? AND enabled=TRUE AND BINARY password_hash=BINARY ?
                """, passwords.encode(newPassword), userId, account[1]);
        return updated == 1 ? null : "合言葉を変更できませんでした。もう一度ログインしてください。";
    }
}
