-- V052: Thin-Skeleton Architecture — disable 7,430 incomplete OSM_T1 noise entries,
--       keeping only curated/official travel decision skeleton in kb_city_guide_entry.
UPDATE kb_city_guide_entry
SET enabled = 0,
    updated_at = CURRENT_TIMESTAMP
WHERE source = 'OSM_T1'
  AND enabled = 1;
