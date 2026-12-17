-- Fresh database schema. Select the intended empty database in the MySQL client first.
CREATE TABLE app_users (
    user_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    display_name VARCHAR(60) NOT NULL,
    affiliation VARCHAR(120) CHARACTER SET utf8mb4 NULL DEFAULT NULL,
    password_hash VARCHAR(160) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    auth_version BIGINT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE persistent_logins (
    username VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    series VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    token VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    last_used TIMESTAMP NOT NULL,
    INDEX idx_logins_last_used (last_used),
    FOREIGN KEY (username) REFERENCES app_users(username) ON DELETE CASCADE
) ENGINE=InnoDB;

SET NAMES utf8mb4;

CREATE TABLE user_genres (
    genre_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    owner_id BIGINT UNSIGNED NOT NULL,
    name VARCHAR(60) NOT NULL,
    color CHAR(7) NULL,
    UNIQUE KEY genre_name (owner_id,name),
    FOREIGN KEY (owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE todos (
    owner_id BIGINT UNSIGNED NOT NULL,
    todo_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    task_name VARCHAR(255) NOT NULL,
    detail_memo VARCHAR(2000) NULL,
    change_version BIGINT NOT NULL DEFAULT 0,
    genre_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    scheduled_date DATE NULL,
    due_date DATE NULL,
    work_end DATE NULL,
    starts_at DATETIME NULL,
    ends_at DATETIME NULL,
    is_daily BOOLEAN NOT NULL DEFAULT FALSE,
    pinned BOOLEAN NOT NULL DEFAULT FALSE,
    progress_status VARCHAR(20) NOT NULL,
    deleted_at DATETIME NULL,
    trash_expires_at DATETIME NULL,
    completed_at DATETIME NULL DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (todo_id),
    CONSTRAINT chk_todos_progress_status
        CHECK (progress_status IN ('COMPLETED', 'NOT_COMPLETED', 'NOT_STARTED', 'IN_PROGRESS')),
    INDEX idx_todos_scheduled_date (scheduled_date),
    INDEX idx_todos_due_date (due_date),
    INDEX idx_todos_progress_status (progress_status),
    INDEX idx_todos_owner_active (owner_id, deleted_at),
    INDEX idx_todos_owner_schedule(owner_id,deleted_at,starts_at,ends_at),
    INDEX idx_todos_trash_expiry (trash_expires_at, owner_id),
    FOREIGN KEY (owner_id) REFERENCES app_users(user_id),
    FOREIGN KEY (genre_id) REFERENCES user_genres(genre_id) ON DELETE SET NULL
);

CREATE TABLE template_suggestion_state (
    owner_id BIGINT UNSIGNED NOT NULL,
    name_hash BINARY(32) NOT NULL,
    registrations BIGINT UNSIGNED NOT NULL DEFAULT 0,
    muted BOOLEAN NOT NULL DEFAULT FALSE,
    offered_todo_id BIGINT UNSIGNED NULL,
    PRIMARY KEY(owner_id,name_hash),
    UNIQUE KEY uq_suggestion_todo(offered_todo_id),
    FOREIGN KEY(owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE,
    FOREIGN KEY(offered_todo_id) REFERENCES todos(todo_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE todo_templates (
    owner_id BIGINT UNSIGNED NOT NULL,
    template_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    template_name VARCHAR(100) NOT NULL,
    genre_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    detail_memo TEXT NULL,
    standard_days INT NULL,
    day_method VARCHAR(10) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (template_id),
    FOREIGN KEY (owner_id) REFERENCES app_users(user_id),
    FOREIGN KEY (genre_id) REFERENCES user_genres(genre_id) ON DELETE SET NULL
);

CREATE TABLE todo_template_items (
    template_item_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    template_id BIGINT UNSIGNED NOT NULL,
    task_name VARCHAR(255) NOT NULL,
    is_daily BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order INT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (template_item_id),
    CONSTRAINT fk_template_items_template
        FOREIGN KEY (template_id) REFERENCES todo_templates (template_id)
        ON DELETE CASCADE,
    INDEX idx_template_items_template_order (template_id, sort_order)
);

CREATE TABLE app_settings (
    settings_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    owner_id BIGINT UNSIGNED NOT NULL UNIQUE,
    progress_mode VARCHAR(20) NULL,
    display_mode VARCHAR(20) NULL,
    theme_color VARCHAR(50) NULL,
    background_key VARCHAR(50) NULL,
    brightness_mode VARCHAR(10) NULL,
    companion_code VARCHAR(50) NULL,
    workday_mask TINYINT UNSIGNED NOT NULL DEFAULT 127,
    holidays_off BOOLEAN NOT NULL DEFAULT FALSE,
    button_style VARCHAR(20) NOT NULL DEFAULT 'HITODAMA',
    shared_preferences JSON NULL,
    settings_revision BIGINT UNSIGNED NOT NULL DEFAULT 0,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (settings_id),
    FOREIGN KEY (owner_id) REFERENCES app_users(user_id),
    CONSTRAINT chk_app_settings_progress_mode
        CHECK (progress_mode IS NULL OR progress_mode IN ('TWO_STEP', 'THREE_STEP')),
    CONSTRAINT chk_app_settings_display_mode
        CHECK (display_mode IS NULL OR display_mode IN ('SIMPLE', 'YOKAI')),
    CONSTRAINT chk_app_settings_brightness_mode
        CHECK (brightness_mode IS NULL OR brightness_mode IN ('LIGHT', 'DARK')),
    CONSTRAINT chk_app_settings_workday_mask CHECK (workday_mask <= 127),
    CONSTRAINT chk_app_settings_button_style CHECK (button_style IN ('OFUDA', 'HITODAMA', 'STONE'))
);

CREATE TABLE notice_history (
    notice_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT UNSIGNED NOT NULL,
    notice_date DATE NOT NULL,
    kind VARCHAR(7) NOT NULL,
    occurred_at DATETIME(3) NOT NULL,
    content TEXT NULL,
    speech_facts JSON NULL,
    read_flag BOOLEAN NOT NULL DEFAULT FALSE,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE KEY uk_notice_owner_date_kind (owner_id, notice_date, kind),
    FOREIGN KEY (owner_id) REFERENCES app_users(user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

DELIMITER //
CREATE TRIGGER app_users_revoke_credentials
BEFORE UPDATE ON app_users FOR EACH ROW
BEGIN
    IF BINARY NEW.password_hash <> BINARY OLD.password_hash OR NEW.enabled <> OLD.enabled
       OR NEW.auth_version <> OLD.auth_version THEN
        SET NEW.auth_version = OLD.auth_version + 1;
        DELETE FROM persistent_logins WHERE username = OLD.username;
    END IF;
END//
DELIMITER ;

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

CREATE TABLE todo_repeat_rule (
    rule_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT UNSIGNED NOT NULL,
    task_name VARCHAR(255) NOT NULL,
    detail_memo VARCHAR(2000) NULL,
    rule_mode VARCHAR(10) NOT NULL,
    weekday_mask INT NOT NULL,
    month_day INT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NULL,
    respect_work BOOLEAN NOT NULL DEFAULT TRUE,
    missing_day VARCHAR(8) NOT NULL DEFAULT 'SKIP',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    rule_version BIGINT NOT NULL DEFAULT 0,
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
-- Verification only; preserve existing tasks and account credentials.
CREATE TABLE construction_workspace (
 owner_id BIGINT UNSIGNED PRIMARY KEY,
 document_json JSON NOT NULL,
 revision BIGINT NOT NULL DEFAULT 0,
 FOREIGN KEY(owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) ENGINE=InnoDB;
