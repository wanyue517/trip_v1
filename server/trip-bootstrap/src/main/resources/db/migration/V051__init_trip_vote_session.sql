-- V051: Companion lightweight voting session & records (zero-login H5 collaborative voting)
CREATE TABLE IF NOT EXISTS trip_vote_session (
    id BIGINT PRIMARY KEY,
    token VARCHAR(64) NOT NULL UNIQUE,
    trip_id BIGINT NOT NULL,
    city_node_key VARCHAR(64) NOT NULL,
    city_name VARCHAR(64) NOT NULL,
    owner_id BIGINT NOT NULL,
    title VARCHAR(120) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL,
    INDEX idx_vote_trip_city (trip_id, city_node_key, created_at)
);

CREATE TABLE IF NOT EXISTS trip_vote_record (
    id BIGINT PRIMARY KEY,
    session_id BIGINT NOT NULL,
    voter_nickname VARCHAR(64) NOT NULL,
    item_title VARCHAR(120) NOT NULL,
    vote VARCHAR(16) NOT NULL, -- UP, DOWN, SUGGEST
    note VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL,
    INDEX idx_vote_rec_session (session_id, item_title)
);
