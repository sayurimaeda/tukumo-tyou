-- Apply once before deploying the workday settings feature.
ALTER TABLE app_settings ADD COLUMN workday_mask TINYINT UNSIGNED NOT NULL DEFAULT 127,
    ADD CONSTRAINT chk_app_settings_workday_mask CHECK (workday_mask <= 127);