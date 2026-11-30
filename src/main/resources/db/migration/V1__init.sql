CREATE TABLE account (
    id      INTEGER NOT NULL PRIMARY KEY,
    mid     BIGINT  NOT NULL,
    uname   VARCHAR(255) NOT NULL,
    face    VARCHAR(1024) NOT NULL,
    cookies TEXT    NOT NULL
);

CREATE TABLE follower (
    mid                BIGINT NOT NULL PRIMARY KEY,
    uname              VARCHAR(255)  NOT NULL,
    face               VARCHAR(1024) NOT NULL,
    sign               TEXT NOT NULL,
    official_desc      VARCHAR(512),
    official_type      INTEGER NOT NULL,
    vip_status         INTEGER NOT NULL,
    is_mutual          BOOLEAN NOT NULL,
    followed_at        TIMESTAMP,
    is_deactivated     BOOLEAN NOT NULL,
    last_upload_at     TIMESTAMP,
    uploads_checked_at TIMESTAMP,
    synced_at          TIMESTAMP NOT NULL
);

CREATE TABLE follow_group (
    tag_id     BIGINT NOT NULL PRIMARY KEY,
    name       VARCHAR(255) NOT NULL,
    count      INTEGER NOT NULL,
    is_special BOOLEAN NOT NULL
);

CREATE TABLE follower_group (
    mid    BIGINT NOT NULL,
    tag_id BIGINT NOT NULL,
    PRIMARY KEY (mid, tag_id),
    FOREIGN KEY (mid) REFERENCES follower (mid) ON DELETE CASCADE,
    FOREIGN KEY (tag_id) REFERENCES follow_group (tag_id) ON DELETE CASCADE
);

CREATE TABLE video (
    bvid     VARCHAR(32) NOT NULL PRIMARY KEY,
    mid      BIGINT NOT NULL,
    title    VARCHAR(1024) NOT NULL,
    cover    VARCHAR(1024) NOT NULL,
    pub_at   TIMESTAMP NOT NULL,
    duration INTEGER NOT NULL,
    source   VARCHAR(16) NOT NULL
);
CREATE INDEX idx_video_mid_pub_at ON video (mid, pub_at);

CREATE TABLE pending_unfollow (
    mid      BIGINT NOT NULL PRIMARY KEY,
    added_at TIMESTAMP NOT NULL,
    note     TEXT
);

CREATE TABLE setting (
    setting_key   VARCHAR(128) NOT NULL PRIMARY KEY,
    setting_value TEXT NOT NULL
);
