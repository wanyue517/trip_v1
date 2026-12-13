CREATE TABLE day_plan (
    id BIGINT NOT NULL PRIMARY KEY,
    trip_version_id BIGINT NOT NULL,
    node_key VARCHAR(64) NOT NULL,
    day_index INT NOT NULL,
    local_date DATE NULL,
    summary VARCHAR(255) NOT NULL,
    available_from VARCHAR(16) NOT NULL DEFAULT '09:00',
    available_to VARCHAR(16) NOT NULL DEFAULT '21:00',
    CONSTRAINT uk_day_plan_ver_node_idx UNIQUE (trip_version_id, node_key, day_index),
    CONSTRAINT fk_day_plan_ver FOREIGN KEY (trip_version_id) REFERENCES trip_version(id)
);

CREATE TABLE plan_item (
    id BIGINT NOT NULL PRIMARY KEY,
    day_plan_id BIGINT NOT NULL,
    item_key VARCHAR(64) NOT NULL,
    seq INT NOT NULL,
    type VARCHAR(24) NOT NULL,
    title VARCHAR(120) NOT NULL,
    place_ref VARCHAR(120),
    starts_at VARCHAR(16),
    ends_at VARCHAR(16),
    duration_min INT NOT NULL DEFAULT 90,
    ticket_info VARCHAR(120),
    open_hours_status VARCHAR(64),
    notes VARCHAR(255),
    latitude DOUBLE NULL,
    longitude DOUBLE NULL,
    locked BOOLEAN NOT NULL DEFAULT FALSE,
    optional_item BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_plan_item_day FOREIGN KEY (day_plan_id) REFERENCES day_plan(id)
);

CREATE INDEX idx_plan_item_day_seq ON plan_item(day_plan_id, seq);

CREATE TABLE hotel_zone (
    id BIGINT NOT NULL PRIMARY KEY,
    trip_version_id BIGINT NOT NULL,
    node_key VARCHAR(64) NOT NULL,
    zone_name VARCHAR(120) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    price_range VARCHAR(64) NOT NULL,
    transit_convenience VARCHAR(120) NOT NULL,
    recommended BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_hotel_zone_ver FOREIGN KEY (trip_version_id) REFERENCES trip_version(id)
);

CREATE INDEX idx_hotel_zone_ver_node ON hotel_zone(trip_version_id, node_key);
