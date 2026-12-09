CREATE TABLE IF NOT EXISTS notice_history (
    notice_date DATE NOT NULL,
    kind VARCHAR(7) NOT NULL,
    occurred_at DATETIME(3) NOT NULL,
    content TEXT NULL,
    speech_facts JSON NULL,
    read_flag BOOLEAN NOT NULL DEFAULT FALSE,
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (notice_date, kind)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
