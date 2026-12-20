-- V047: Calibrate overstated urban check-in POI durations in Chongqing
UPDATE kb_city_guide_entry
SET duration_min = 105
WHERE city_name = '重庆'
  AND title LIKE '%李子坝%'
  AND duration_min > 120;
