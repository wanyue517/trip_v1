CREATE TABLE IF NOT EXISTS kb_intercity_corridor (
    id BIGINT PRIMARY KEY,
    from_city_id BIGINT,
    to_city_id BIGINT,
    from_city_name VARCHAR(64) NOT NULL,
    to_city_name VARCHAR(64) NOT NULL,
    corridor_type VARCHAR(32) NOT NULL,
    line_name VARCHAR(128) NOT NULL,
    from_station VARCHAR(128),
    to_station VARCHAR(128),
    duration_minutes INT NOT NULL,
    fare_min DECIMAL(10, 2) NOT NULL,
    fare_max DECIMAL(10, 2) NOT NULL,
    bidirectional BOOLEAN NOT NULL DEFAULT TRUE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_intercity_corridor UNIQUE (from_city_name, to_city_name, line_name)
);

CREATE INDEX idx_intercity_corridor_pair ON kb_intercity_corridor (from_city_name, to_city_name, enabled);
