-- Verification-only prototype; do not apply to normal DB before adoption.
CREATE TABLE todo_repeat_rule (
    rule_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT UNSIGNED NOT NULL,
    task_name VARCHAR(255) NOT NULL,
    detail_memo VARCHAR(2000) NULL,
    rule_mode VARCHAR(10) NOT NULL,
    weekday_mask INT NOT NULL,
    month_day INT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    FOREIGN KEY (owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE todo_repeat_occurrence (
    rule_id BIGINT UNSIGNED NOT NULL,
    occurrence_date DATE NOT NULL,
    todo_id BIGINT UNSIGNED NULL,
    PRIMARY KEY (rule_id, occurrence_date),
    FOREIGN KEY (rule_id) REFERENCES todo_repeat_rule(rule_id) ON DELETE CASCADE,
    FOREIGN KEY (todo_id) REFERENCES todos(todo_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
