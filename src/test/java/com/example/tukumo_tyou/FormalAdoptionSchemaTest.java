package com.example.tukumo_tyou;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class FormalAdoptionSchemaTest {
    @Test void freshSchemaIncludesTheAdoptedFeatureDataStructures() throws Exception {
        String schema = Files.readString(Path.of("docs/deployment/portfolio-schema.sql")).toLowerCase(Locale.ROOT);
        for (String declaration : new String[]{"create table user_genres", "genre_id char(36)", "work_end date",
                "starts_at datetime", "standard_days int", "create table template_suggestion_state",
                "create table todo_repeat_rule", "respect_work boolean", "create table construction_workspace",
                "create table workday_override"}) assertTrue(schema.contains(declaration), declaration);
        assertFalse(schema.contains("verification-only prototype"));
    }

    @Test void upgradeSqlIsGuardedIdempotentAndDoesNotRewriteApplicationRows() throws Exception {
        String sql = Files.readString(Path.of("docs/migrations/add-adopted-feature-schema.sql")).toLowerCase(Locale.ROOT);
        assertTrue(sql.contains("information_schema.columns"));
        assertTrue(sql.contains("information_schema.key_column_usage"));
        assertTrue(sql.contains("create table if not exists user_genres"));
        assertTrue(sql.contains("create table if not exists template_suggestion_state"));
        assertTrue(sql.contains("do 0"));
        assertTrue(sql.contains("@adopted_db = 'tukumo_stage3_verify'"));
        assertTrue(sql.contains("__adopted_wrong_database__"));
        assertFalse(Pattern.compile("(?im)^\\s*(update|delete)\\s+").matcher(sql).find());
        assertFalse(sql.contains("use tukumo_stage3_verify"));
        assertFalse(sql.contains("127.0.0.1:3306"));
    }
}
