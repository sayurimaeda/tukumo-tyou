-- Fictional data only. Run once after portfolio-schema.sql on an empty demo database.
USE tukumo_portfolio;
SET NAMES utf8mb4;
SET time_zone = '+09:00';

START TRANSACTION;
INSERT INTO app_settings (
    settings_id, progress_mode, display_mode, brightness_mode, theme_color, background_key,
    companion_code, workday_mask, holidays_off
) VALUES (1, 'THREE_STEP', 'YOKAI', 'LIGHT', '#8874a6', 'mist-purple', 'kappa', 62, TRUE);

INSERT INTO todos (task_name, scheduled_date, due_date, is_daily, progress_status, completed_at, deleted_at)
VALUES
    ('資料の見出しを整える', CURRENT_DATE, CURRENT_DATE, FALSE, 'IN_PROGRESS', NULL, NULL),
    ('提出用の表紙を確認する', CURRENT_DATE, NULL, FALSE, 'COMPLETED', CURRENT_TIMESTAMP, NULL),
    ('道具を点検する', NULL, NULL, TRUE, 'NOT_STARTED', NULL, NULL),
    ('チェック結果をまとめる', NULL, DATE_SUB(CURRENT_DATE, INTERVAL 2 DAY), FALSE, 'NOT_STARTED', NULL, NULL),
    ('提出日を確認する', NULL, DATE_ADD(CURRENT_DATE, INTERVAL 3 DAY), FALSE, 'NOT_STARTED', NULL, NULL),
    ('旧い下書きを片付ける', NULL, NULL, FALSE, 'NOT_STARTED', NULL, CURRENT_TIMESTAMP);

INSERT INTO todo_templates (template_name) VALUES ('提出前の点検');
SET @demo_template = LAST_INSERT_ID();
INSERT INTO todo_template_items (template_id, task_name, sort_order)
VALUES (@demo_template, '見出しを確認する', 0), (@demo_template, '日付を確認する', 1);
COMMIT;
