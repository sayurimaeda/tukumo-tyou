package com.example.tukumo_tyou;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.ibatis.annotations.Delete;
import org.junit.jupiter.api.Test;

class TrashRetentionSqlContractTest {
    @Test void purgeQueryRequiresOwnerTrashStateAndKnownExpiredDeadline() throws Exception {
        Delete delete = TodoMapper.class.getMethod("purgeExpiredTrash", long.class,
                java.time.LocalDateTime.class, int.class).getAnnotation(Delete.class);
        assertNotNull(delete);
        String sql = String.join(" ", delete.value()).replaceAll("\\s+", " ").toLowerCase();
        assertTrue(sql.contains("owner_id=#{owner}"));
        assertTrue(sql.contains("deleted_at is not null"));
        assertTrue(sql.contains("trash_expires_at is not null"));
        assertTrue(sql.contains("trash_expires_at <= #{now}"));
        assertTrue(sql.contains("limit #{limit}"));
    }

    @Test void migrationOnlyBackfillsExistingTrashWithThirtyDayGrace() throws Exception {
        String sql = Files.readString(Path.of("docs/migrations/add-trash-retention.sql"))
                .replaceAll("\\s+", " ").toLowerCase();
        assertTrue(sql.contains("database() = 'tukumo_stage3_verify'"));
        assertTrue(sql.contains("fr-052-trash-retention-v1"));
        assertTrue(sql.contains("not @fr052_applied"));
        assertTrue(sql.contains("utc_timestamp() + interval 9 hour"));
        assertTrue(sql.contains("date_add(@fr052_cutover_jst, interval 30 day)"));
        assertTrue(sql.contains("where deleted_at is not null and trash_expires_at is null"));
        assertFalse(sql.contains("delete from todos"));
    }

    @Test void restoreRemainsAvailableAfterExpiryUntilTheRowIsActuallyPurged() throws Exception {
        String xml = Files.readString(Path.of("src/main/resources/mapper/TodoMapper.xml"));
        var matcher = java.util.regex.Pattern.compile("<update id=\"restore\"[^>]*>(.*?)</update>",
                java.util.regex.Pattern.DOTALL).matcher(xml);
        assertTrue(matcher.find());
        String restore = matcher.group(1).toLowerCase();
        assertTrue(restore.contains("deleted_at = null"));
        assertTrue(restore.contains("trash_expires_at = null"));
        assertTrue(restore.contains("deleted_at is not null"));
        assertFalse(restore.contains("trash_expires_at >"));

        String page = Files.readString(Path.of("src/main/resources/templates/trash.html"));
        assertTrue(page.contains("完全削除の処理待ちです。完全削除されるまでは復元できます。"));
        assertTrue(page.contains("<button class=\"btn\" type=\"submit\">復元</button>"));
    }

    @Test void migrationPreservesUpdatedAtWhenAssigningLegacyTrashGracePeriod() throws Exception {
        String sql = Files.readString(Path.of("docs/migrations/add-trash-retention.sql"))
                .replaceAll("\\s+", " ").toLowerCase();
        assertTrue(sql.contains("set trash_expires_at = date_add(@fr052_cutover_jst, interval 30 day), updated_at = updated_at"));
    }
}
