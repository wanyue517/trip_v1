-- V030: First-class structured node metadata on city_stop & per-user drive_affinity on user_preference
ALTER TABLE city_stop ADD COLUMN node_type VARCHAR(24) NOT NULL DEFAULT 'CITY';
ALTER TABLE city_stop ADD COLUMN parent_city_name VARCHAR(64) NULL;
ALTER TABLE user_preference ADD COLUMN drive_affinity DECIMAL(5,3) NOT NULL DEFAULT 0.150;
