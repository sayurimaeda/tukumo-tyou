package com.example.tukumo_tyou;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class TrashRetentionBackupTest {
    @Test void versionFiveTaskKeepsTrashExpiryAndLegacyTaskDoesNotInventOne() throws Exception {
        Todo todo = new Todo();
        todo.setTaskName("専用のバックアップ試験データ");
        todo.setDaily(false);
        todo.setProgressStatus("NOT_STARTED");
        todo.setDeletedAt(LocalDateTime.of(2026, 7, 1, 9, 0));
        todo.setTrashExpiresAt(LocalDateTime.of(2026, 7, 31, 9, 0));
        DataTransferService.Task exported = DataTransferService.Task.from(todo);
        assertEquals(todo.getDeletedAt(), exported.deletedAt());
        assertEquals(todo.getTrashExpiresAt(), exported.trashExpiresAt());

        String oldTask = """
                {"taskName":"old-backup","daily":false,"progressStatus":"NOT_STARTED","pinned":false}
                """;
        DataTransferService.Task legacy = JsonMapper.builder().build().readValue(oldTask, DataTransferService.Task.class);
        assertNull(legacy.deletedAt());
        assertNull(legacy.trashExpiresAt());
    }
}
