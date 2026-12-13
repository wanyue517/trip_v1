ALTER TABLE kb_city_guide_entry ADD COLUMN closed_weekdays VARCHAR(32) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN reservation_required BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE kb_city_guide_entry ADD COLUMN season_scores_json VARCHAR(255) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN crowd_level VARCHAR(16) NOT NULL DEFAULT 'MEDIUM';
ALTER TABLE kb_city_guide_entry ADD COLUMN physical_intensity INT NOT NULL DEFAULT 2;
ALTER TABLE kb_city_guide_entry ADD COLUMN pitfall_warning VARCHAR(255) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN anti_mainstream BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE kb_city_guide_entry ADD COLUMN status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE';

CREATE TABLE kb_city_profile (
    id BIGINT NOT NULL PRIMARY KEY,
    city_code VARCHAR(32) NOT NULL UNIQUE,
    city_name VARCHAR(64) NOT NULL,
    province VARCHAR(64) NOT NULL,
    region VARCHAR(32),
    season_scores_json VARCHAR(255),
    crowd_level VARCHAR(16) NOT NULL DEFAULT 'MEDIUM',
    recommended_days_min INT NOT NULL DEFAULT 2,
    recommended_days_max INT NOT NULL DEFAULT 4,
    tags_json VARCHAR(512),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE kb_user_feedback (
    id BIGINT NOT NULL PRIMARY KEY,
    poi_id BIGINT NULL,
    city_name VARCHAR(64) NOT NULL,
    poi_title VARCHAR(120) NOT NULL,
    user_id BIGINT NOT NULL,
    feedback_type VARCHAR(32) NOT NULL,
    detail VARCHAR(500),
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL,
    resolved_at TIMESTAMP NULL
);

CREATE INDEX idx_feedback_status ON kb_user_feedback(status, created_at);

CREATE TABLE app_home_banner (
    id BIGINT NOT NULL PRIMARY KEY,
    title VARCHAR(80) NOT NULL,
    subtitle VARCHAR(120),
    image_url VARCHAR(512),
    gradient_start VARCHAR(16) NOT NULL DEFAULT '#1D63ED',
    gradient_end VARCHAR(16) NOT NULL DEFAULT '#0D7A68',
    action_prompt VARCHAR(255) NOT NULL,
    sort_order INT NOT NULL DEFAULT 10,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL
);

CREATE TABLE ai_skill_config (
    skill_id VARCHAR(64) NOT NULL PRIMARY KEY,
    display_name VARCHAR(80) NOT NULL,
    category VARCHAR(32) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    priority INT NOT NULL DEFAULT 100,
    updated_at TIMESTAMP NOT NULL
);
