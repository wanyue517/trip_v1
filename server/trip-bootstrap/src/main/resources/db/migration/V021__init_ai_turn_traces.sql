-- V021: AI Conversation Turn Trace & Tool-Call Span Observability
-- Strictly MySQL 8 & H2 compatible

CREATE TABLE ai_turn_trace (
    id BIGINT PRIMARY KEY,
    conversation_id BIGINT NOT NULL,
    owner_id BIGINT NOT NULL,
    user_message_id BIGINT NULL,
    assistant_message_id BIGINT NULL,
    user_input TEXT NULL,
    current_city VARCHAR(64) NULL,
    model_name VARCHAR(128) NULL,
    intent_mode VARCHAR(48) NULL,
    strategy_name VARCHAR(96) NULL,
    parsed_intent_json TEXT NULL,
    assistant_reply TEXT NULL,
    blocks_summary VARCHAR(255) NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'SUCCESS',
    error_message VARCHAR(500) NULL,
    span_count INT NOT NULL DEFAULT 0,
    total_latency_ms INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_ai_turn_trace_conv ON ai_turn_trace (conversation_id, created_at);
CREATE INDEX idx_ai_turn_trace_created ON ai_turn_trace (created_at);
CREATE INDEX idx_ai_turn_trace_mode ON ai_turn_trace (intent_mode, status);

CREATE TABLE ai_trace_span (
    id BIGINT PRIMARY KEY,
    trace_id BIGINT NOT NULL,
    seq INT NOT NULL,
    span_type VARCHAR(32) NOT NULL,
    span_name VARCHAR(128) NOT NULL,
    input_json TEXT NULL,
    output_json TEXT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'OK',
    latency_ms INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_ai_trace_span_trace ON ai_trace_span (trace_id, seq);
