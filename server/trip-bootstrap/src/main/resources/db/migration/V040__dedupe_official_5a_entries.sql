-- Disable duplicate MCT_OFFICIAL_5A rows where full-rich curated BATCH entries already exist
-- (caused by half-width vs full-width parentheses in title deduplication)
UPDATE kb_city_guide_entry
SET enabled = 0, status = 'ARCHIVED'
WHERE id IN (950032, 950193)
  AND source = 'MCT_OFFICIAL_5A';
