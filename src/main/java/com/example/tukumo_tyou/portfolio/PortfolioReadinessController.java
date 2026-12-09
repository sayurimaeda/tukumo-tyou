package com.example.tukumo_tyou.portfolio;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Profile("portfolio")
@RestController
public class PortfolioReadinessController {
    private final JdbcTemplate database;

    public PortfolioReadinessController(JdbcTemplate database) {
        this.database = database;
    }

    @GetMapping("/healthz")
    ResponseEntity<Void> readiness() {
        try {
            Integer row = database.queryForObject(
                    "SELECT settings_id FROM app_settings WHERE settings_id = 1", Integer.class);
            return Integer.valueOf(1).equals(row) ? ResponseEntity.ok().build()
                    : ResponseEntity.status(503).build();
        } catch (DataAccessException exception) {
            return ResponseEntity.status(503).build();
        }
    }
}
