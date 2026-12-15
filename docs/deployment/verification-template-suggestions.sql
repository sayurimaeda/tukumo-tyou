-- Only for the isolated development database. No existing task is counted retroactively.
CREATE TABLE IF NOT EXISTS tukumo_stage3_verify.template_suggestion_state (
    owner_id BIGINT UNSIGNED NOT NULL,
    name_hash BINARY(32) NOT NULL,
    registrations BIGINT UNSIGNED NOT NULL DEFAULT 0,
    muted BOOLEAN NOT NULL DEFAULT FALSE,
    offered_todo_id BIGINT UNSIGNED NULL,
    PRIMARY KEY (owner_id, name_hash),
    UNIQUE KEY uq_suggestion_todo (offered_todo_id),
    FOREIGN KEY (owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE,
    FOREIGN KEY (offered_todo_id) REFERENCES todos(todo_id) ON DELETE SET NULL
) ENGINE=InnoDB;
