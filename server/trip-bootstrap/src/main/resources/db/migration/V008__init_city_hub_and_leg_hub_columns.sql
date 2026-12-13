-- V008: Multi-hub transport knowledge base and exact hub coordinates/access cost on transport_leg

CREATE TABLE kb_city_hub (
    id BIGINT NOT NULL PRIMARY KEY,
    city_code VARCHAR(32) NOT NULL,
    city_name VARCHAR(64) NOT NULL,
    hub_name VARCHAR(100) NOT NULL,
    hub_type VARCHAR(24) NOT NULL,
    hub_tier VARCHAR(24) NOT NULL DEFAULT 'MAIN',
    latitude DECIMAL(10, 6) NOT NULL,
    longitude DECIMAL(10, 6) NOT NULL,
    distance_to_center_km DECIMAL(6, 2) NOT NULL DEFAULT 8.00,
    metro_lines VARCHAR(128),
    metro_minutes INT NOT NULL DEFAULT 25,
    metro_cost DECIMAL(8, 2) NOT NULL DEFAULT 5.00,
    taxi_minutes INT NOT NULL DEFAULT 25,
    taxi_cost DECIMAL(8, 2) NOT NULL DEFAULT 35.00,
    recommended BOOLEAN NOT NULL DEFAULT TRUE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_kb_hub_city ON kb_city_hub (city_name, hub_type, enabled);

ALTER TABLE transport_leg ADD COLUMN from_hub_lat DECIMAL(10, 6);
ALTER TABLE transport_leg ADD COLUMN from_hub_lng DECIMAL(10, 6);
ALTER TABLE transport_leg ADD COLUMN to_hub_lat DECIMAL(10, 6);
ALTER TABLE transport_leg ADD COLUMN to_hub_lng DECIMAL(10, 6);
ALTER TABLE transport_leg ADD COLUMN from_access_min INT;
ALTER TABLE transport_leg ADD COLUMN from_access_cost DECIMAL(8, 2);
ALTER TABLE transport_leg ADD COLUMN to_access_min INT;
ALTER TABLE transport_leg ADD COLUMN to_access_cost DECIMAL(8, 2);
ALTER TABLE transport_leg ADD COLUMN hub_note VARCHAR(255);
