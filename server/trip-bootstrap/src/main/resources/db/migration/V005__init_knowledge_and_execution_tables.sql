CREATE TABLE kb_city_guide_entry (
    id BIGINT NOT NULL PRIMARY KEY,
    city_code VARCHAR(32) NOT NULL,
    city_name VARCHAR(64) NOT NULL,
    category VARCHAR(24) NOT NULL,
    title VARCHAR(120) NOT NULL,
    summary VARCHAR(255),
    price_range VARCHAR(64),
    transit_convenience VARCHAR(120),
    ticket_info VARCHAR(120),
    open_hours_status VARCHAR(120),
    duration_min INT NOT NULL DEFAULT 90,
    latitude DOUBLE NULL,
    longitude DOUBLE NULL,
    recommended BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order INT NOT NULL DEFAULT 100,
    source VARCHAR(32) NOT NULL DEFAULT 'ADMIN_IMPORT',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_kb_city_cat ON kb_city_guide_entry(city_code, category, enabled, sort_order);

CREATE TABLE checkin_record (
    id BIGINT NOT NULL PRIMARY KEY,
    trip_id BIGINT NOT NULL,
    owner_id BIGINT NOT NULL,
    node_key VARCHAR(64) NOT NULL,
    city_code VARCHAR(32),
    city_name VARCHAR(64) NOT NULL,
    plan_item_id BIGINT NULL,
    place_name VARCHAR(120) NOT NULL,
    status VARCHAR(32) NOT NULL,
    source VARCHAR(32) NOT NULL,
    latitude DOUBLE NULL,
    longitude DOUBLE NULL,
    accuracy_m DOUBLE NULL,
    note VARCHAR(255),
    arrived_at TIMESTAMP NOT NULL,
    confirmed_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_checkin_owner_status ON checkin_record(owner_id, status);
CREATE INDEX idx_checkin_trip ON checkin_record(trip_id, created_at);

CREATE TABLE travel_photo (
    id BIGINT NOT NULL PRIMARY KEY,
    trip_id BIGINT NOT NULL,
    owner_id BIGINT NOT NULL,
    checkin_id BIGINT NULL,
    city_name VARCHAR(64) NOT NULL,
    file_url VARCHAR(512) NOT NULL,
    thumbnail_url VARCHAR(512),
    caption VARCHAR(255),
    taken_at TIMESTAMP NULL,
    latitude DOUBLE NULL,
    longitude DOUBLE NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_photo_trip ON travel_photo(trip_id, created_at);
CREATE INDEX idx_photo_owner ON travel_photo(owner_id, created_at);
