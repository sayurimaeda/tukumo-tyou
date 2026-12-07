-- Run once against the existing tukumo_db database. Existing rows remain unchanged.
ALTER TABLE todos
    ADD COLUMN completed_at DATETIME NULL DEFAULT NULL;
