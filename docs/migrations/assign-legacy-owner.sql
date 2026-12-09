-- In the same administrator connection, set @legacy_owner_username to the verified
-- existing user's newly registered login name before running this script.
DELIMITER //
CREATE PROCEDURE assign_verified_legacy_owner()
BEGIN
    DECLARE destination BIGINT UNSIGNED DEFAULT NULL;
    DECLARE unchanged_settings INT DEFAULT 0;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    START TRANSACTION;
    SELECT user_id INTO destination FROM app_users
        WHERE username = @legacy_owner_username AND enabled = TRUE FOR UPDATE;
    IF destination IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Verify and specify an enabled destination account';
    END IF;
    SELECT COUNT(*) INTO unchanged_settings FROM app_settings
        WHERE owner_id = destination AND settings_revision = 0 AND shared_preferences IS NULL
        FOR UPDATE;
    IF unchanged_settings <> 1
       OR EXISTS (SELECT 1 FROM todos WHERE owner_id = destination)
       OR EXISTS (SELECT 1 FROM todo_templates WHERE owner_id = destination)
       OR EXISTS (SELECT 1 FROM notice_history WHERE owner_id = destination) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Destination must be a new account with its untouched settings';
    END IF;
    IF EXISTS (SELECT 1 FROM app_settings WHERE owner_id IS NULL) THEN
        DELETE FROM app_settings WHERE owner_id = destination;
        UPDATE app_settings SET owner_id = destination, updated_at = updated_at WHERE owner_id IS NULL;
    END IF;
    UPDATE todos SET owner_id = destination, updated_at = updated_at WHERE owner_id IS NULL;
    UPDATE todo_templates SET owner_id = destination, updated_at = updated_at WHERE owner_id IS NULL;
    UPDATE notice_history SET owner_id = destination WHERE owner_id IS NULL;
    COMMIT;
END//
DELIMITER ;
CALL assign_verified_legacy_owner();
DROP PROCEDURE assign_verified_legacy_owner;
SET @legacy_owner_username = NULL;
