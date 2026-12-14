-- Verification only; preserve existing tasks and account credentials.
CREATE TABLE construction_workspace (
 owner_id BIGINT UNSIGNED PRIMARY KEY,
 document_json JSON NOT NULL,
 revision BIGINT NOT NULL DEFAULT 0,
 FOREIGN KEY(owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) ENGINE=InnoDB;
