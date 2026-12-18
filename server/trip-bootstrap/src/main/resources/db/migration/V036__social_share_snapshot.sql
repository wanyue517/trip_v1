-- V036: Unified Travel Share Snapshot fields on social_post
-- Supports MOMENT / TRIP_FULL / TRIP_PLAN / CITY_GUIDE in one Discovery Waterfall feed.
-- Single-column ALTER statements for strict MySQL 8 + H2 compatibility.

ALTER TABLE social_post ADD COLUMN post_type VARCHAR(24) NOT NULL DEFAULT 'MOMENT';
ALTER TABLE social_post ADD COLUMN ref_stop_node_key VARCHAR(64) NULL;
ALTER TABLE social_post ADD COLUMN origin_city_name VARCHAR(64) NULL;
ALTER TABLE social_post ADD COLUMN cover_url VARCHAR(512) NULL;
ALTER TABLE social_post ADD COLUMN summary_tag VARCHAR(128) NULL;
ALTER TABLE social_post ADD COLUMN snapshot_json LONGTEXT NULL;
ALTER TABLE social_post ADD COLUMN fork_count INT NOT NULL DEFAULT 0;

CREATE INDEX idx_social_post_type_pub ON social_post(post_type, visibility, status, created_at);
