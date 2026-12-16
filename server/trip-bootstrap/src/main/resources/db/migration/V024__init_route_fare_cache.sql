CREATE TABLE IF NOT EXISTS kb_route_fare_cache (
    id BIGINT PRIMARY KEY,
    from_city_name VARCHAR(64) NOT NULL,
    to_city_name VARCHAR(64) NOT NULL,
    transport_mode VARCHAR(24) NOT NULL,
    travel_date VARCHAR(16) NOT NULL DEFAULT '',
    from_station VARCHAR(128),
    to_station VARCHAR(128),
    duration_minutes INT NOT NULL,
    price_min DECIMAL(10, 2) NOT NULL,
    price_max DECIMAL(10, 2) NOT NULL,
    sample_service_no VARCHAR(64),
    provider VARCHAR(64) NOT NULL,
    verification VARCHAR(32) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_route_fare_cache UNIQUE (from_city_name, to_city_name, transport_mode, travel_date)
);

CREATE INDEX idx_route_fare_expires ON kb_route_fare_cache (expires_at);
