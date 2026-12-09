package com.example.tukumo_tyou;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

@Transactional
abstract class ScopedRegressionTest {
    @Autowired JdbcTemplate accountFixtures;

    @BeforeEach
    void createAccountScope() {
        String username = "qa-" + UUID.randomUUID().toString().substring(0, 20);
        accountFixtures.update("INSERT INTO app_users (username, display_name, password_hash) VALUES (?, 'QA', '!')", username);
        long id = accountFixtures.queryForObject("SELECT user_id FROM app_users WHERE username = ?", Long.class, username);
        accountFixtures.update("INSERT INTO app_settings (owner_id) VALUES (?)", id);
        var principal = new AccountScope.Principal(id, username, "", true, 0);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
    }

    @AfterEach
    void clearAccountScope() { SecurityContextHolder.clearContext(); }
}
