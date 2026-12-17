-- Formal adopted feature schema for the isolated verification DB only.
-- Existing rows are retained. This is not a fresh-install script.
-- Take and verify an encrypted backup before applying. Never execute manually as part of Codex work.
SET @adopted_db = DATABASE();
SET @adopted_guard = IF(@adopted_db = 'tukumo_stage3_verify', 'DO 0', 'SELECT * FROM __adopted_wrong_database__');
PREPARE adopted_guard FROM @adopted_guard; EXECUTE adopted_guard; DEALLOCATE PREPARE adopted_guard;

CREATE TABLE IF NOT EXISTS user_genres (
    genre_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    owner_id BIGINT UNSIGNED NOT NULL,
    name VARCHAR(60) NOT NULL,
    color CHAR(7) NULL,
    UNIQUE KEY genre_name (owner_id,name),
    CONSTRAINT fk_user_genres_owner FOREIGN KEY (owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 ENGINE=InnoDB;

SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todos' AND column_name='genre_id'),'DO 0','ALTER TABLE todos ADD genre_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todos' AND column_name='work_end'),'DO 0','ALTER TABLE todos ADD work_end DATE NULL');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todos' AND column_name='starts_at'),'DO 0','ALTER TABLE todos ADD starts_at DATETIME NULL');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todos' AND column_name='ends_at'),'DO 0','ALTER TABLE todos ADD ends_at DATETIME NULL');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='todos' AND index_name='idx_todos_owner_schedule'),'DO 0','CREATE INDEX idx_todos_owner_schedule ON todos(owner_id,deleted_at,starts_at,ends_at)');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.key_column_usage WHERE constraint_schema=DATABASE() AND table_name='todos' AND column_name='genre_id' AND referenced_table_name='user_genres'),'DO 0','ALTER TABLE todos ADD CONSTRAINT fk_todos_genre FOREIGN KEY(genre_id) REFERENCES user_genres(genre_id) ON DELETE SET NULL');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;

SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_templates' AND column_name='genre_id'),'DO 0','ALTER TABLE todo_templates ADD genre_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_templates' AND column_name='detail_memo'),'DO 0','ALTER TABLE todo_templates ADD detail_memo TEXT NULL');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_templates' AND column_name='standard_days'),'DO 0','ALTER TABLE todo_templates ADD standard_days INT NULL');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_templates' AND column_name='day_method'),'DO 0','ALTER TABLE todo_templates ADD day_method VARCHAR(10) NULL');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.key_column_usage WHERE constraint_schema=DATABASE() AND table_name='todo_templates' AND column_name='genre_id' AND referenced_table_name='user_genres'),'DO 0','ALTER TABLE todo_templates ADD CONSTRAINT fk_templates_genre FOREIGN KEY(genre_id) REFERENCES user_genres(genre_id) ON DELETE SET NULL');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;

CREATE TABLE IF NOT EXISTS todo_repeat_rule (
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
    CONSTRAINT fk_repeat_owner FOREIGN KEY(owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_repeat_rule' AND column_name='end_date' AND is_nullable='NO'),'ALTER TABLE todo_repeat_rule MODIFY end_date DATE NULL','DO 0');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='todo_repeat_rule') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_repeat_rule' AND column_name='respect_work'),'ALTER TABLE todo_repeat_rule ADD respect_work BOOLEAN NOT NULL DEFAULT TRUE','DO 0');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='todo_repeat_rule') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_repeat_rule' AND column_name='missing_day'),'ALTER TABLE todo_repeat_rule ADD missing_day VARCHAR(8) NOT NULL DEFAULT ''SKIP''','DO 0');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
SET @adopted_ddl = IF(EXISTS(SELECT 1 FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='todo_repeat_rule') AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='todo_repeat_rule' AND column_name='rule_version'),'ALTER TABLE todo_repeat_rule ADD rule_version BIGINT NOT NULL DEFAULT 0','DO 0');
PREPARE adopted_ddl FROM @adopted_ddl; EXECUTE adopted_ddl; DEALLOCATE PREPARE adopted_ddl;
CREATE TABLE IF NOT EXISTS todo_repeat_occurrence (
    rule_id BIGINT UNSIGNED NOT NULL,
    occurrence_date DATE NOT NULL,
    todo_id BIGINT UNSIGNED NULL,
    PRIMARY KEY(rule_id,occurrence_date),
    CONSTRAINT fk_occurrence_rule FOREIGN KEY(rule_id) REFERENCES todo_repeat_rule(rule_id) ON DELETE CASCADE,
    CONSTRAINT fk_occurrence_todo FOREIGN KEY(todo_id) REFERENCES todos(todo_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS template_suggestion_state (
    owner_id BIGINT UNSIGNED NOT NULL,
    name_hash BINARY(32) NOT NULL,
    registrations BIGINT UNSIGNED NOT NULL DEFAULT 0,
    muted BOOLEAN NOT NULL DEFAULT FALSE,
    offered_todo_id BIGINT UNSIGNED NULL,
    PRIMARY KEY(owner_id,name_hash),
    UNIQUE KEY uq_suggestion_todo(offered_todo_id),
    CONSTRAINT fk_suggestion_owner FOREIGN KEY(owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE,
    CONSTRAINT fk_suggestion_todo FOREIGN KEY(offered_todo_id) REFERENCES todos(todo_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS workday_override (
    owner_id BIGINT UNSIGNED NOT NULL,
    work_date DATE NOT NULL,
    working BOOLEAN NOT NULL,
    PRIMARY KEY(owner_id,work_date),
    FOREIGN KEY(owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS construction_workspace (
    owner_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    document_json JSON NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    FOREIGN KEY(owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) ENGINE=InnoDB;
