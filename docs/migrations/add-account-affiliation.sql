-- Run only on the verification container with tukumo_stage3_verify selected.
-- No backfill. Existing profiles have no affiliation until edited by the owner.
SET @affiliation_ddl = IF(
    DATABASE() = 'tukumo_stage3_verify' AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE() AND table_name = 'app_users' AND column_name = 'affiliation'
    ),
    'ALTER TABLE tukumo_stage3_verify.app_users ADD COLUMN affiliation VARCHAR(120) CHARACTER SET utf8mb4 NULL DEFAULT NULL',
    'DO 0'
);
PREPARE add_affiliation FROM @affiliation_ddl;
EXECUTE add_affiliation;
DEALLOCATE PREPARE add_affiliation;
SET @affiliation_ddl = NULL;
