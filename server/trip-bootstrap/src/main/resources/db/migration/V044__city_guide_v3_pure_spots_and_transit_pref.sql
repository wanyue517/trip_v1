-- V044: City Guide V3 — Pure spot timelines, optional city start point, and implicit city transit preference.

-- 1. Optional start point (e.g. user hotel / custom anchor) stored cleanly on city_stop, never as plan_item cards
ALTER TABLE city_stop ADD COLUMN start_point_name VARCHAR(128) NULL;
ALTER TABLE city_stop ADD COLUMN start_point_lat DOUBLE NULL;
ALTER TABLE city_stop ADD COLUMN start_point_lng DOUBLE NULL;

-- 2. Implicitly learned in-city transit preference (EMA scores updated silently from navigation usage)
ALTER TABLE user_preference ADD COLUMN city_transit_pref VARCHAR(16) NOT NULL DEFAULT 'AUTO';
ALTER TABLE user_preference ADD COLUMN transit_score_transit DOUBLE NOT NULL DEFAULT 0;
ALTER TABLE user_preference ADD COLUMN transit_score_drive DOUBLE NOT NULL DEFAULT 0;

-- 3. Remove legacy rigid HOTEL / ANCHOR placeholder cards from existing dev plan_item rows (no production data)
DELETE FROM plan_item
WHERE UPPER(type) = 'HOTEL'
   OR UPPER(COALESCE(poi_type, '')) = 'ANCHOR'
   OR UPPER(type) = 'TRANSIT';
