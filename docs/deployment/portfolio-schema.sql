-- Run once on a newly provisioned, separate demo database. Never apply to the local database.
USE tukumo_portfolio;
SET NAMES utf8mb4;

CREATE TABLE todos (
    todo_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    task_name VARCHAR(255) NOT NULL,
    scheduled_date DATE NULL,
    due_date DATE NULL,
    is_daily BOOLEAN NOT NULL DEFAULT FALSE,
    progress_status VARCHAR(20) NOT NULL,
    deleted_at DATETIME NULL,
    completed_at DATETIME NULL DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (todo_id),
    CONSTRAINT chk_todos_progress_status
        CHECK (progress_status IN ('COMPLETED', 'NOT_COMPLETED', 'NOT_STARTED', 'IN_PROGRESS')),
    INDEX idx_todos_scheduled_date (scheduled_date),
    INDEX idx_todos_due_date (due_date),
    INDEX idx_todos_progress_status (progress_status),
    INDEX idx_todos_deleted_at (deleted_at)
);

CREATE TABLE todo_templates (
    template_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    template_name VARCHAR(100) NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (template_id)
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
    settings_id TINYINT UNSIGNED NOT NULL DEFAULT 1,
    progress_mode VARCHAR(20) NULL,
    display_mode VARCHAR(20) NULL,
    theme_color VARCHAR(50) NULL,
    background_key VARCHAR(50) NULL,
    brightness_mode VARCHAR(10) NULL,
    companion_code VARCHAR(50) NULL,
    workday_mask TINYINT UNSIGNED NOT NULL DEFAULT 127,
    holidays_off BOOLEAN NOT NULL DEFAULT FALSE,
    button_style VARCHAR(20) NOT NULL DEFAULT 'HITODAMA',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (settings_id),
    CONSTRAINT chk_app_settings_single_row CHECK (settings_id = 1),
    CONSTRAINT chk_app_settings_progress_mode
        CHECK (progress_mode IS NULL OR progress_mode IN ('TWO_STEP', 'THREE_STEP')),
    CONSTRAINT chk_app_settings_display_mode
        CHECK (display_mode IS NULL OR display_mode IN ('SIMPLE', 'YOKAI')),
    CONSTRAINT chk_app_settings_brightness_mode
        CHECK (brightness_mode IS NULL OR brightness_mode IN ('LIGHT', 'DARK')),
    CONSTRAINT chk_app_settings_workday_mask CHECK (workday_mask <= 127),
    CONSTRAINT chk_app_settings_button_style CHECK (button_style IN ('OFUDA', 'HITODAMA', 'STONE'))
);
