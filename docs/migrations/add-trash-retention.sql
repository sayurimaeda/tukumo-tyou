-- FR-052 migration. Intended only for tukumo_stage3_verify.
-- Read docs/migrations/fr052-verification-procedure.md first.
-- This file is idempotent for sequential reruns and is never run by the application/task.

SET @fr052_target_ok = DATABASE() = 'tukumo_stage3_verify';
SET @fr052_target_guard = IF(@fr052_target_ok, 'DO 0', 'SELECT * FROM __fr052_wrong_database__');
PREPARE fr052_guard FROM @fr052_target_guard;
EXECUTE fr052_guard;
DEALLOCATE PREPARE fr052_guard;

CREATE TABLE IF NOT EXISTS tukumo_schema_migrations (
    migration_id VARCHAR(100) NOT NULL PRIMARY KEY,
    applied_at DATETIME NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

SET @fr052_applied = EXISTS (
    SELECT 1 FROM tukumo_schema_migrations WHERE migration_id = 'FR-052-trash-retention-v1'
);
SET @fr052_add_column = IF(
    NOT @fr052_applied AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'todos' AND column_name = 'trash_expires_at'
    ),
    'ALTER TABLE todos ADD COLUMN trash_expires_at DATETIME NULL',
    'DO 0'
);
PREPARE fr052_column FROM @fr052_add_column;
EXECUTE fr052_column;
DEALLOCATE PREPARE fr052_column;

SET @fr052_add_index = IF(
    NOT @fr052_applied AND NOT EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE() AND table_name = 'todos' AND index_name = 'idx_todos_trash_expiry'
    ),
    'CREATE INDEX idx_todos_trash_expiry ON todos (trash_expires_at, owner_id)',
    'DO 0'
);
PREPARE fr052_index FROM @fr052_add_index;
EXECUTE fr052_index;
DEALLOCATE PREPARE fr052_index;

-- Use one Japanese-time cutover instant. Existing trash receives at least 30 days;
-- active rows and rows without a known deleted_at are untouched.
SET @fr052_cutover_jst = UTC_TIMESTAMP() + INTERVAL 9 HOUR;
SET @fr052_backfill = IF(
    NOT @fr052_applied,
    'UPDATE todos SET trash_expires_at = DATE_ADD(@fr052_cutover_jst, INTERVAL 30 DAY), updated_at = updated_at WHERE deleted_at IS NOT NULL AND trash_expires_at IS NULL',
    'DO 0'
);
PREPARE fr052_backfill_stmt FROM @fr052_backfill;
EXECUTE fr052_backfill_stmt;
DEALLOCATE PREPARE fr052_backfill_stmt;

INSERT INTO tukumo_schema_migrations (migration_id, applied_at)
SELECT 'FR-052-trash-retention-v1', @fr052_cutover_jst
WHERE NOT @fr052_applied;
