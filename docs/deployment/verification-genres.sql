-- Apply once with the verification runner, after checking the port and SELECT DATABASE().
USE tukumo_stage3_verify;
CREATE TABLE user_genres (
 genre_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
 owner_id BIGINT UNSIGNED NOT NULL,
 name VARCHAR(60) NOT NULL,
 color CHAR(7) NULL,
 UNIQUE KEY genre_name (owner_id,name),
 FOREIGN KEY (owner_id) REFERENCES app_users(user_id) ON DELETE CASCADE
) CHARACTER SET utf8mb4;
ALTER TABLE todos
 ADD genre_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD work_end DATE NULL,
 ADD FOREIGN KEY (genre_id) REFERENCES user_genres(genre_id) ON DELETE SET NULL;
ALTER TABLE todo_templates
 ADD genre_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD detail_memo TEXT NULL,
 ADD standard_days INT NULL,
 ADD day_method VARCHAR(10) NULL,
 ADD FOREIGN KEY (genre_id) REFERENCES user_genres(genre_id) ON DELETE SET NULL;
