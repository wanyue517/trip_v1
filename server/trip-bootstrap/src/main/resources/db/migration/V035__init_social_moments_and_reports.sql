CREATE TABLE IF NOT EXISTS social_post (
    id BIGINT PRIMARY KEY,
    author_id BIGINT NOT NULL,
    author_name VARCHAR(64) NOT NULL,
    trip_id BIGINT NULL,
    city_id BIGINT NULL,
    city_name VARCHAR(64) NULL,
    poi_id BIGINT NULL,
    poi_title_snapshot VARCHAR(128) NULL,
    title VARCHAR(120) NULL,
    content TEXT NOT NULL,
    media_type VARCHAR(16) NOT NULL DEFAULT 'TEXT',
    visibility VARCHAR(24) NOT NULL DEFAULT 'PUBLIC',
    like_count INT NOT NULL DEFAULT 0,
    comment_count INT NOT NULL DEFAULT 0,
    bookmark_count INT NOT NULL DEFAULT 0,
    report_count INT NOT NULL DEFAULT 0,
    status VARCHAR(24) NOT NULL DEFAULT 'PUBLISHED',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_social_post_city_pub ON social_post (city_name, visibility, status, created_at);
CREATE INDEX idx_social_post_author ON social_post (author_id, created_at);

CREATE TABLE IF NOT EXISTS social_post_media (
    id BIGINT PRIMARY KEY,
    post_id BIGINT NOT NULL,
    media_asset_id BIGINT NULL,
    media_type VARCHAR(16) NOT NULL,
    media_url VARCHAR(500) NOT NULL,
    cover_url VARCHAR(500) NULL,
    width INT NULL,
    height INT NULL,
    duration_sec INT NULL,
    sort_order INT NOT NULL DEFAULT 0
);

CREATE INDEX idx_social_media_post ON social_post_media (post_id, sort_order);

CREATE TABLE IF NOT EXISTS social_post_comment (
    id BIGINT PRIMARY KEY,
    post_id BIGINT NOT NULL,
    author_id BIGINT NOT NULL,
    author_name VARCHAR(64) NOT NULL,
    root_comment_id BIGINT NULL,
    reply_to_user_id BIGINT NULL,
    reply_to_name VARCHAR(64) NULL,
    content VARCHAR(1000) NOT NULL,
    like_count INT NOT NULL DEFAULT 0,
    report_count INT NOT NULL DEFAULT 0,
    status VARCHAR(24) NOT NULL DEFAULT 'PUBLISHED',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_social_comment_post ON social_post_comment (post_id, status, created_at);

CREATE TABLE IF NOT EXISTS social_post_interaction (
    id BIGINT PRIMARY KEY,
    post_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    action_type VARCHAR(16) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_social_interaction UNIQUE (post_id, user_id, action_type)
);

CREATE INDEX idx_social_inter_user ON social_post_interaction (user_id, action_type, created_at);

CREATE TABLE IF NOT EXISTS social_report (
    id BIGINT PRIMARY KEY,
    target_type VARCHAR(16) NOT NULL,
    target_id BIGINT NOT NULL,
    reporter_id BIGINT NOT NULL,
    reason_code VARCHAR(32) NOT NULL,
    reason_detail VARCHAR(500) NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    review_note VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_at TIMESTAMP NULL,
    CONSTRAINT uk_social_report UNIQUE (target_type, target_id, reporter_id)
);

CREATE INDEX idx_social_report_status ON social_report (status, created_at);
