-- Verification-only quality improvements. Existing rows are retained.
ALTER TABLE todo_repeat_rule MODIFY end_date DATE NULL,
    ADD respect_work BOOLEAN NOT NULL DEFAULT TRUE,
    ADD missing_day VARCHAR(8) NOT NULL DEFAULT 'SKIP',
    ADD rule_version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE todo_operation_history
    ADD after_status VARCHAR(20) NULL,
    ADD after_due DATE NULL,
    ADD after_completed DATETIME(6) NULL,
    ADD after_pinned BOOLEAN NULL,
    ADD snapshot_name VARCHAR(255) NULL,
    ADD batch_id VARCHAR(36) NULL;
CREATE TABLE account_restore_receipt (
    owner_id BIGINT UNSIGNED NOT NULL,
    file_hash CHAR(64) NOT NULL,
    restored_at DATETIME NOT NULL,
    PRIMARY KEY(owner_id,file_hash),
    FOREIGN KEY(owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) ENGINE=InnoDB;
