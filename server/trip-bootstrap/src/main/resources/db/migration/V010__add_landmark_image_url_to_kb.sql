-- V010: Add cover image URL to kb_city_guide_entry for city landmark detail cards (MySQL 8 & H2 compatible)

ALTER TABLE kb_city_guide_entry ADD COLUMN image_url VARCHAR(512);
