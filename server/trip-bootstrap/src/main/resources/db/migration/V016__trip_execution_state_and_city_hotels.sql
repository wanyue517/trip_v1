-- V016: Persist trip execution state (started/phase/active stop) and multi-hotel memory per city
-- Strictly MySQL 8 & H2 compatible

ALTER TABLE trip ADD COLUMN started_at TIMESTAMP NULL;
ALTER TABLE trip ADD COLUMN ended_at TIMESTAMP NULL;
ALTER TABLE trip ADD COLUMN active_stop_id BIGINT NULL;
ALTER TABLE trip ADD COLUMN active_phase VARCHAR(24) DEFAULT 'NOT_STARTED';

CREATE TABLE trip_city_hotel (
    id BIGINT PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    trip_id BIGINT NULL,
    city_stop_id BIGINT NULL,
    city_id BIGINT NULL,
    city_name VARCHAR(64) NOT NULL,
    hotel_name VARCHAR(120) NOT NULL,
    address VARCHAR(255) NULL,
    latitude DECIMAL(10, 6) NULL,
    longitude DECIMAL(10, 6) NULL,
    check_in_date DATE NULL,
    check_out_date DATE NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    last_used_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_trip_city_hotel_owner_city ON trip_city_hotel (owner_id, city_name, last_used_at);
CREATE INDEX idx_trip_city_hotel_trip_stop ON trip_city_hotel (trip_id, city_stop_id);
