-- V027: Dynamic Scheduled Job Center, Incremental Diff Review Queue,
-- Entity Lifecycle Change History, and Scenic Spot Booking Lead-Time Rules.

ALTER TABLE kb_city_guide_entry ADD COLUMN booking_lead_days INT NOT NULL DEFAULT 0;
ALTER TABLE kb_city_guide_entry ADD COLUMN booking_difficulty VARCHAR(16) NOT NULL DEFAULT 'EASY';
ALTER TABLE kb_city_guide_entry ADD COLUMN booking_channel VARCHAR(255) NULL;

CREATE TABLE IF NOT EXISTS sys_scheduled_job (
    id BIGINT PRIMARY KEY,
    job_code VARCHAR(64) NOT NULL UNIQUE,
    job_name VARCHAR(120) NOT NULL,
    job_group VARCHAR(32) NOT NULL,
    description VARCHAR(255) NULL,
    cron_expr VARCHAR(64) NOT NULL,
    interval_label VARCHAR(64) NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    notify_email_enabled TINYINT(1) NOT NULL DEFAULT 1,
    notify_email_to VARCHAR(255) NULL,
    last_run_at TIMESTAMP NULL,
    last_status VARCHAR(24) NULL,
    last_summary VARCHAR(255) NULL,
    next_run_at TIMESTAMP NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS sys_job_execution_log (
    id BIGINT PRIMARY KEY,
    job_id BIGINT NOT NULL,
    job_code VARCHAR(64) NOT NULL,
    trigger_type VARCHAR(16) NOT NULL,
    status VARCHAR(24) NOT NULL,
    fetched_count INT NOT NULL DEFAULT 0,
    proposals_created INT NOT NULL DEFAULT 0,
    proposals_merged INT NOT NULL DEFAULT 0,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    summary VARCHAR(500) NULL,
    error_message TEXT NULL,
    started_at TIMESTAMP NOT NULL,
    finished_at TIMESTAMP NULL
);
CREATE INDEX idx_job_exec_code ON sys_job_execution_log (job_code, started_at);

CREATE TABLE IF NOT EXISTS kb_change_proposal (
    id BIGINT PRIMARY KEY,
    dedup_key VARCHAR(160) NOT NULL,
    batch_date DATE NOT NULL,
    last_seen_date DATE NOT NULL,
    hit_count INT NOT NULL DEFAULT 1,
    priority VARCHAR(16) NOT NULL DEFAULT 'P2_NORMAL',
    module_type VARCHAR(32) NOT NULL,
    action_type VARCHAR(16) NOT NULL,
    target_entity_id BIGINT NULL,
    city_name VARCHAR(64) NULL,
    title VARCHAR(160) NOT NULL,
    diff_summary VARCHAR(500) NULL,
    before_json TEXT NULL,
    after_json TEXT NOT NULL,
    evidence_json TEXT NULL,
    confidence INT NOT NULL DEFAULT 80,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    reviewed_by VARCHAR(64) NULL,
    reviewed_at TIMESTAMP NULL,
    review_note VARCHAR(255) NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_proposal_status_pri ON kb_change_proposal (status, priority, batch_date);
CREATE INDEX idx_proposal_dedup ON kb_change_proposal (dedup_key, status);

CREATE TABLE IF NOT EXISTS kb_entity_change_log (
    id BIGINT PRIMARY KEY,
    entity_type VARCHAR(32) NOT NULL,
    entity_id BIGINT NOT NULL,
    city_name VARCHAR(64) NULL,
    entity_title VARCHAR(160) NOT NULL,
    change_type VARCHAR(32) NOT NULL,
    diff_summary VARCHAR(500) NULL,
    before_json TEXT NULL,
    after_json TEXT NULL,
    source_url VARCHAR(512) NULL,
    proposal_id BIGINT NULL,
    operator VARCHAR(64) NOT NULL DEFAULT 'ADMIN',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_change_log_entity ON kb_entity_change_log (entity_type, entity_id, created_at);
