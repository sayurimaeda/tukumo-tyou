-- Prototype only. Apply to the isolated verification database, never normal DB without adoption.
ALTER TABLE todos ADD COLUMN detail_memo VARCHAR(2000) NULL;
ALTER TABLE todos ADD COLUMN change_version BIGINT NOT NULL DEFAULT 0;

CREATE TABLE todo_operation_history (
    operation_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT UNSIGNED NOT NULL,
    todo_id BIGINT UNSIGNED NOT NULL,
    operation_kind VARCHAR(32) NOT NULL,
    operated_at DATETIME(6) NOT NULL,
    before_status VARCHAR(20) NULL,
    before_due DATE NULL,
    before_completed DATETIME(6) NULL,
    before_pinned BOOLEAN NULL,
    after_token VARCHAR(128) NOT NULL,
    undone BOOLEAN NOT NULL DEFAULT FALSE,
    INDEX idx_operation_owner (owner_id, operation_id),
    FOREIGN KEY (owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE,
    FOREIGN KEY (todo_id) REFERENCES todos(todo_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
