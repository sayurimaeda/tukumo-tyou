CREATE TABLE app_users (
    user_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    display_name VARCHAR(60) NOT NULL,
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

ALTER TABLE todos
    ADD COLUMN owner_id BIGINT UNSIGNED NULL,
    ADD INDEX idx_todos_owner_active (owner_id, deleted_at),
    ADD FOREIGN KEY (owner_id) REFERENCES app_users(user_id);

ALTER TABLE todo_templates
    ADD COLUMN owner_id BIGINT UNSIGNED NULL,
    ADD INDEX idx_templates_owner (owner_id),
    ADD FOREIGN KEY (owner_id) REFERENCES app_users(user_id);

SET @drop_legacy_settings_check = IF(
    EXISTS (SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
        WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'app_settings'
          AND CONSTRAINT_NAME = 'chk_app_settings_single_row' AND CONSTRAINT_TYPE = 'CHECK'),
    'ALTER TABLE app_settings DROP CHECK chk_app_settings_single_row',
    'DO 0');
PREPARE settings_migration FROM @drop_legacy_settings_check;
EXECUTE settings_migration;
DEALLOCATE PREPARE settings_migration;
SET @drop_legacy_settings_check = NULL;

ALTER TABLE app_settings
    MODIFY settings_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    ADD COLUMN owner_id BIGINT UNSIGNED NULL UNIQUE,
    ADD FOREIGN KEY (owner_id) REFERENCES app_users(user_id);

ALTER TABLE notice_history
    DROP PRIMARY KEY,
    ADD COLUMN notice_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    ADD COLUMN owner_id BIGINT UNSIGNED NULL,
    ADD UNIQUE KEY uk_notice_owner_date_kind (owner_id, notice_date, kind),
    ADD FOREIGN KEY (owner_id) REFERENCES app_users(user_id);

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
