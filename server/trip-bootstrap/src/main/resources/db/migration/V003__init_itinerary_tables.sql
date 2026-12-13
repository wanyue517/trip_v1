CREATE TABLE trip (
    id BIGINT NOT NULL PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    title VARCHAR(160) NOT NULL,
    state VARCHAR(24) NOT NULL,
    timezone VARCHAR(64) NOT NULL,
    current_version INT NOT NULL DEFAULT 1,
    start_date DATE NULL,
    end_date DATE NULL,
    total_days INT NOT NULL DEFAULT 1,
    budget_min DECIMAL(12, 2) NULL,
    budget_max DECIMAL(12, 2) NULL,
    source_plan_id BIGINT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_trip_owner_idem UNIQUE (owner_id, idempotency_key)
);

CREATE INDEX idx_trip_owner_state ON trip(owner_id, state, updated_at);

CREATE TABLE trip_version (
    id BIGINT NOT NULL PRIMARY KEY,
    trip_id BIGINT NOT NULL,
    version_no INT NOT NULL,
    base_version_no INT NULL,
    actor_id BIGINT NOT NULL,
    reason VARCHAR(255) NOT NULL,
    snapshot_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_trip_ver UNIQUE (trip_id, version_no),
    CONSTRAINT fk_ver_trip FOREIGN KEY (trip_id) REFERENCES trip(id)
);

CREATE TABLE city_stop (
    id BIGINT NOT NULL PRIMARY KEY,
    trip_version_id BIGINT NOT NULL,
    node_key VARCHAR(64) NOT NULL,
    seq INT NOT NULL,
    city_code VARCHAR(32) NOT NULL,
    display_name VARCHAR(80) NOT NULL,
    province VARCHAR(64),
    role VARCHAR(24) NOT NULL,
    source VARCHAR(32) NOT NULL,
    required BOOLEAN NOT NULL DEFAULT TRUE,
    stay_nights INT NOT NULL DEFAULT 0,
    latitude DOUBLE NULL,
    longitude DOUBLE NULL,
    crs VARCHAR(16) NOT NULL DEFAULT 'GCJ-02',
    highlights_json TEXT,
    CONSTRAINT uk_stop_ver_key UNIQUE (trip_version_id, node_key),
    CONSTRAINT fk_stop_ver FOREIGN KEY (trip_version_id) REFERENCES trip_version(id)
);

CREATE TABLE transport_leg (
    id BIGINT NOT NULL PRIMARY KEY,
    trip_version_id BIGINT NOT NULL,
    leg_key VARCHAR(64) NOT NULL,
    from_node_key VARCHAR(64) NOT NULL,
    to_node_key VARCHAR(64) NOT NULL,
    from_name VARCHAR(80) NOT NULL,
    to_name VARCHAR(80) NOT NULL,
    mode VARCHAR(24) NOT NULL,
    from_station VARCHAR(80),
    to_station VARCHAR(80),
    duration_min INT NULL,
    price_min DECIMAL(12, 2) NULL,
    price_max DECIMAL(12, 2) NULL,
    verification VARCHAR(32) NOT NULL,
    geometry_type VARCHAR(24) NOT NULL,
    CONSTRAINT uk_leg_ver_key UNIQUE (trip_version_id, leg_key),
    CONSTRAINT fk_leg_ver FOREIGN KEY (trip_version_id) REFERENCES trip_version(id)
);
