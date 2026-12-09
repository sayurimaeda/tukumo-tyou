-- Fictional data only. Run once after portfolio-schema.sql on an empty demo database.
-- Select the isolated portfolio database in the MySQL client first.
SET NAMES utf8mb4;
SET time_zone = '+09:00';

START TRANSACTION;
INSERT INTO app_users(user_id, username, display_name, password_hash, enabled)
VALUES (1, 'portfolio_demo', '閲覧用の見本', '!', FALSE);
INSERT INTO app_settings (
    settings_id, owner_id, progress_mode, display_mode, brightness_mode, theme_color, background_key,
    companion_code, workday_mask, holidays_off
) VALUES (1, 1, 'THREE_STEP', 'YOKAI', 'LIGHT', '#8874a6', 'mist-purple', 'kappa', 62, TRUE);

INSERT INTO todos (owner_id, task_name, scheduled_date, due_date, is_daily, progress_status, completed_at, deleted_at)
VALUES
    (1, '資料の見出しを整える', CURRENT_DATE, CURRENT_DATE, FALSE, 'IN_PROGRESS', NULL, NULL),
    (1, '提出用の表紙を確認する', CURRENT_DATE, NULL, FALSE, 'COMPLETED', CURRENT_TIMESTAMP, NULL),
    (1, '道具を点検する', NULL, NULL, TRUE, 'NOT_STARTED', NULL, NULL),
    (1, 'チェック結果をまとめる', NULL, DATE_SUB(CURRENT_DATE, INTERVAL 2 DAY), FALSE, 'NOT_STARTED', NULL, NULL),
    (1, '提出日を確認する', NULL, DATE_ADD(CURRENT_DATE, INTERVAL 3 DAY), FALSE, 'NOT_STARTED', NULL, NULL),
    (1, '旧い下書きを片付ける', NULL, NULL, FALSE, 'NOT_STARTED', NULL, CURRENT_TIMESTAMP);

INSERT INTO todo_templates (owner_id, template_name) VALUES (1, '提出前の点検');
SET @demo_template = LAST_INSERT_ID();
INSERT INTO todo_template_items (template_id, task_name, sort_order)
VALUES (@demo_template, '見出しを確認する', 0), (@demo_template, '日付を確認する', 1);
COMMIT;
