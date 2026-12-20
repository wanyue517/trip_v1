-- V053: Permanently purge all legacy OSM_T1 POI rows and their orphaned tag relations.
DELETE FROM kb_poi_tag_rel
WHERE poi_id IN (SELECT id FROM kb_city_guide_entry WHERE source = 'OSM_T1');

DELETE FROM kb_city_guide_entry
WHERE source = 'OSM_T1';
