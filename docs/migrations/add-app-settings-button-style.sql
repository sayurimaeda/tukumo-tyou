-- Apply manually to tukumo_db after reviewing and approving the change.
-- Existing rows keep all settings and inherit the current Hitodama design.
ALTER TABLE app_settings
    ADD COLUMN button_style VARCHAR(20) NOT NULL DEFAULT 'HITODAMA',
    ADD CONSTRAINT chk_app_settings_button_style
        CHECK (button_style IN ('OFUDA', 'HITODAMA', 'STONE'));
