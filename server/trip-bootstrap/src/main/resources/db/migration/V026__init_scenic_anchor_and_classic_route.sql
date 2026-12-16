-- V026: Dual-Level Route Nodes (City + Scenic Anchor) & DB-Backed Classic Route Catalog
-- Note: Standalone nationwide scenic anchor tags & classic route seed rows live in
-- server/scripts/data-import/10_scenic_anchors_and_classic_routes.sql (never mixed into Flyway schema migrations).

ALTER TABLE kb_city_guide_entry ADD COLUMN is_route_anchor TINYINT(1) NOT NULL DEFAULT 0;
ALTER TABLE kb_city_guide_entry ADD COLUMN anchor_name VARCHAR(64) NULL;

CREATE TABLE IF NOT EXISTS kb_classic_route (
    id BIGINT PRIMARY KEY,
    route_code VARCHAR(64) NOT NULL UNIQUE,
    title VARCHAR(120) NOT NULL,
    origin_city VARCHAR(64) NOT NULL,
    region_tag VARCHAR(64) NOT NULL,
    transport_mode VARCHAR(32) NOT NULL DEFAULT 'DRIVE',
    min_days INT NOT NULL DEFAULT 3,
    max_days INT NOT NULL DEFAULT 5,
    round_trip TINYINT(1) NOT NULL DEFAULT 1,
    nodes_json TEXT NOT NULL,
    summary VARCHAR(255) NULL,
    popularity INT NOT NULL DEFAULT 85,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_classic_route_origin ON kb_classic_route (origin_city, enabled);
CREATE INDEX idx_classic_route_region ON kb_classic_route (region_tag, enabled);
