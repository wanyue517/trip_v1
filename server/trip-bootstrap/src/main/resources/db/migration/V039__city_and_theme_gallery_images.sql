-- V039: City & Theme ordered gallery image arrays (JSON string array of URLs)
-- Provinces and combos dynamically derive fallbacks from top popular cities & scenic spots in the same province/combo.
ALTER TABLE kb_city_profile ADD COLUMN gallery_images_json LONGTEXT NULL;
ALTER TABLE kb_trip_theme ADD COLUMN gallery_images_json LONGTEXT NULL;
