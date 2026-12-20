-- V050: User Wishlist Inbox (linked to kb_city_profile) for social/note text-to-map extraction & cross-trip saving
CREATE TABLE IF NOT EXISTS user_wishlist_item (
    id BIGINT PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    city_id BIGINT NULL,
    city_name VARCHAR(64) NOT NULL,
    title VARCHAR(120) NOT NULL,
    category VARCHAR(32) NOT NULL DEFAULT 'SPOT',
    address VARCHAR(255) NULL,
    latitude DOUBLE NOT NULL,
    longitude DOUBLE NOT NULL,
    source_platform VARCHAR(32) NULL,
    source_excerpt VARCHAR(500) NULL,
    matched_kb_poi_id BIGINT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'SAVED',
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    INDEX idx_wishlist_owner_city (owner_id, city_name, status)
);
