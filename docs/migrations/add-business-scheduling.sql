-- Verification only. Existing deadlines/frequency and data are retained.
ALTER TABLE todos ADD starts_at DATETIME NULL, ADD ends_at DATETIME NULL,
    ADD INDEX idx_todos_owner_schedule(owner_id,deleted_at,starts_at,ends_at);
CREATE TABLE workday_override (
    owner_id BIGINT UNSIGNED NOT NULL,
    work_date DATE NOT NULL,
    working BOOLEAN NOT NULL,
    PRIMARY KEY(owner_id,work_date),
    FOREIGN KEY(owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) ENGINE=InnoDB;
