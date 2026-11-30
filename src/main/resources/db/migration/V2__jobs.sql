CREATE TABLE job (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    type        VARCHAR(32) NOT NULL,
    status      VARCHAR(16) NOT NULL,
    pace        VARCHAR(8)  NOT NULL,
    params      TEXT        NOT NULL,
    cursor      TEXT,
    total       INTEGER,
    done        INTEGER     NOT NULL,
    failed      INTEGER     NOT NULL,
    message     TEXT,
    created_at  TIMESTAMP   NOT NULL,
    started_at  TIMESTAMP,
    finished_at TIMESTAMP,
    updated_at  TIMESTAMP   NOT NULL
);

CREATE INDEX idx_job_status_created ON job (status, created_at);

ALTER TABLE follower ADD COLUMN quiet_since TIMESTAMP;
