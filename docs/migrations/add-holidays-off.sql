-- Existing behavior is retained for all rows (holidays follow configured weekdays).
ALTER TABLE app_settings ADD COLUMN holidays_off BOOLEAN NOT NULL DEFAULT FALSE;
