-- V017: Multi-model AI configuration managed dynamically from Admin Console
-- Strictly MySQL 8 & H2 compatible

CREATE TABLE sys_ai_model_config (
    id BIGINT PRIMARY KEY,
    config_name VARCHAR(80) NOT NULL,
    provider VARCHAR(32) NOT NULL DEFAULT 'openai',
    base_url VARCHAR(255) NOT NULL,
    api_key VARCHAR(255) NOT NULL,
    model_name VARCHAR(100) NOT NULL,
    timeout_seconds INT NOT NULL DEFAULT 180,
    temperature DECIMAL(3, 2) NOT NULL DEFAULT 0.30,
    is_active BOOLEAN NOT NULL DEFAULT FALSE,
    remark VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_sys_ai_model_active ON sys_ai_model_config (is_active);
