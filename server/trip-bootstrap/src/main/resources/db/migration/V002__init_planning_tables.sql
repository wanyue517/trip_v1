CREATE TABLE ai_conversation (
    id BIGINT NOT NULL PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    title VARCHAR(160) NOT NULL,
    archived_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_conv_owner_updated ON ai_conversation(owner_id, updated_at);

CREATE TABLE ai_message (
    id BIGINT NOT NULL PRIMARY KEY,
    conversation_id BIGINT NOT NULL,
    role VARCHAR(24) NOT NULL,
    content TEXT NOT NULL,
    blocks_json TEXT,
    client_message_id VARCHAR(64) NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_msg_conv FOREIGN KEY (conversation_id) REFERENCES ai_conversation(id)
);

CREATE INDEX idx_msg_conv_created ON ai_message(conversation_id, created_at);

CREATE TABLE intent_snapshot (
    id BIGINT NOT NULL PRIMARY KEY,
    conversation_id BIGINT NOT NULL,
    version_no INT NOT NULL,
    payload_json TEXT NOT NULL,
    schema_version INT NOT NULL DEFAULT 1,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_intent_conv_ver UNIQUE (conversation_id, version_no),
    CONSTRAINT fk_intent_conv FOREIGN KEY (conversation_id) REFERENCES ai_conversation(id)
);

CREATE TABLE planning_job (
    id BIGINT NOT NULL PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    conversation_id BIGINT NULL,
    kind VARCHAR(32) NOT NULL,
    intent_id BIGINT NOT NULL,
    state VARCHAR(24) NOT NULL,
    stage VARCHAR(48) NOT NULL,
    last_seq INT NOT NULL DEFAULT 0,
    cancel_requested BOOLEAN NOT NULL DEFAULT FALSE,
    idempotency_key VARCHAR(128) NOT NULL,
    error_message VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_job_owner_idem UNIQUE (owner_id, idempotency_key)
);

CREATE TABLE planning_event (
    id BIGINT NOT NULL PRIMARY KEY,
    job_id BIGINT NOT NULL,
    seq INT NOT NULL,
    event_type VARCHAR(48) NOT NULL,
    payload_json TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_event_job_seq UNIQUE (job_id, seq),
    CONSTRAINT fk_event_job FOREIGN KEY (job_id) REFERENCES planning_job(id)
);

CREATE TABLE plan_candidate (
    id BIGINT NOT NULL PRIMARY KEY,
    job_id BIGINT NOT NULL,
    owner_id BIGINT NOT NULL,
    strategy VARCHAR(32) NOT NULL,
    validation_state VARCHAR(24) NOT NULL,
    state VARCHAR(24) NOT NULL,
    payload_json TEXT NOT NULL,
    score_json TEXT,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_cand_job FOREIGN KEY (job_id) REFERENCES planning_job(id)
);

CREATE INDEX idx_cand_job ON plan_candidate(job_id);
