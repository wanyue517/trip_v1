-- V009: City daily cost profile cache (with user expense feedback loop) and time-windowed dynamic advisories

CREATE TABLE kb_city_cost_profile (
    id BIGINT NOT NULL PRIMARY KEY,
    city_name VARCHAR(64) NOT NULL UNIQUE,
    hotel_min DECIMAL(10, 2) NOT NULL DEFAULT 220.00,
    hotel_max DECIMAL(10, 2) NOT NULL DEFAULT 380.00,
    food_daily_min DECIMAL(10, 2) NOT NULL DEFAULT 100.00,
    food_daily_max DECIMAL(10, 2) NOT NULL DEFAULT 180.00,
    ticket_daily_min DECIMAL(10, 2) NOT NULL DEFAULT 60.00,
    ticket_daily_max DECIMAL(10, 2) NOT NULL DEFAULT 150.00,
    local_transit_daily DECIMAL(10, 2) NOT NULL DEFAULT 35.00,
    sample_count INT NOT NULL DEFAULT 1,
    source VARCHAR(32) NOT NULL DEFAULT 'ADMIN',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE kb_dynamic_advisory (
    id BIGINT NOT NULL PRIMARY KEY,
    target_type VARCHAR(16) NOT NULL DEFAULT 'CITY',
    city_name VARCHAR(64) NOT NULL,
    target_name VARCHAR(120) NOT NULL,
    advisory_type VARCHAR(32) NOT NULL,
    severity VARCHAR(16) NOT NULL DEFAULT 'MEDIUM',
    score_penalty INT NOT NULL DEFAULT 20,
    summary VARCHAR(255) NOT NULL,
    source VARCHAR(32) NOT NULL DEFAULT 'ADMIN',
    valid_from DATE NOT NULL,
    valid_until DATE NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_advisory_city_valid ON kb_dynamic_advisory (city_name, enabled, valid_from, valid_until);
