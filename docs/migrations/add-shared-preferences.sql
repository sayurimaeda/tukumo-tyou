-- Apply once to the existing database. NULL means browser preferences can still be imported.
ALTER TABLE app_settings
    ADD COLUMN shared_preferences JSON NULL,
    ADD COLUMN settings_revision BIGINT UNSIGNED NOT NULL DEFAULT 0;
