-- V048: Upgrade day_plan to Geographic Zone Canvas and plan_item to CORE / NEARBY_ALT / WISHLIST tiers with constraint snapshots
ALTER TABLE day_plan
    ADD COLUMN zone_title VARCHAR(64) NULL AFTER summary,
    ADD COLUMN zone_subtitle VARCHAR(128) NULL AFTER zone_title,
    ADD COLUMN zone_center_lat DOUBLE NULL AFTER zone_subtitle,
    ADD COLUMN zone_center_lng DOUBLE NULL AFTER zone_center_lat;

ALTER TABLE plan_item
    ADD COLUMN role_tier VARCHAR(24) NOT NULL DEFAULT 'CORE' AFTER optional_item,
    ADD COLUMN source_type VARCHAR(24) NOT NULL DEFAULT 'SYSTEM' AFTER role_tier,
    ADD COLUMN constraint_json TEXT NULL AFTER source_type;
