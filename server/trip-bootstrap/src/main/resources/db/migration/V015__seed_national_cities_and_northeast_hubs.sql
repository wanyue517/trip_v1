-- V015: Expand kb_city_profile with Northeast (Heilongjiang/Liaoning/Jilin) and major national tourist cities
-- MySQL 8 and H2 (MODE=MySQL) compatible idempotent seed

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150001, '230100', 'HRB', '哈尔滨', '黑龙江', 'TIER2', 45.8038, 126.5350, 2, 4, 93, 'HIGH', '#2865DA', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '哈尔滨');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150002, '231000', 'MDG', '牡丹江', '黑龙江', 'TIER3', 44.5517, 129.6332, 2, 3, 86, 'MEDIUM', '#2865DA', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '牡丹江');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150003, '232701', 'OHE', '漠河', '黑龙江', 'TIER4', 52.9720, 122.5362, 2, 3, 85, 'LOW', '#2865DA', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '漠河');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150004, '230200', 'NDG', '齐齐哈尔', '黑龙江', 'TIER3', 47.3543, 123.9182, 1, 2, 78, 'LOW', '#2865DA', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '齐齐哈尔');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150005, '210200', 'DLC', '大连', '辽宁', 'TIER2', 38.9140, 121.6147, 2, 4, 92, 'HIGH', '#087D68', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '大连');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150006, '210100', 'SHE', '沈阳', '辽宁', 'TIER2', 41.8057, 123.4315, 2, 3, 88, 'MEDIUM', '#B9512A', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '沈阳');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150007, '220100', 'CGQ', '长春', '吉林', 'TIER2', 43.8171, 125.3235, 2, 3, 84, 'MEDIUM', '#2865DA', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '长春');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150008, '222401', 'YNJ', '延吉', '吉林', 'TIER3', 42.8913, 129.5089, 2, 3, 87, 'MEDIUM', '#B9512A', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '延吉');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150009, '530100', 'KMG', '昆明', '云南', 'TIER2', 24.8801, 102.8329, 2, 3, 91, 'MEDIUM', '#087D68', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '昆明');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150010, '532901', 'DLU', '大理', '云南', 'TIER3', 25.6065, 100.2676, 2, 4, 94, 'HIGH', '#087D68', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '大理');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150011, '530700', 'LJG', '丽江', '云南', 'TIER3', 26.8721, 100.2299, 2, 4, 93, 'HIGH', '#087D68', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '丽江');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150012, '450300', 'KWL', '桂林', '广西', 'TIER3', 25.2736, 110.2900, 2, 4, 92, 'HIGH', '#087D68', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '桂林');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150013, '460200', 'SYX', '三亚', '海南', 'TIER3', 18.2528, 109.5119, 3, 5, 95, 'HIGH', '#2865DA', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '三亚');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150014, '350200', 'XMN', '厦门', '福建', 'TIER2', 24.4798, 118.0894, 2, 4, 93, 'HIGH', '#2865DA', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '厦门');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150015, '430100', 'CSX', '长沙', '湖南', 'TIER2', 28.2282, 112.9388, 2, 4, 93, 'HIGH', '#B9512A', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '长沙');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150016, '520100', 'KWE', '贵阳', '贵州', 'TIER2', 26.6470, 106.6302, 2, 3, 87, 'MEDIUM', '#087D68', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '贵阳');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150017, '650100', 'URC', '乌鲁木齐', '新疆', 'TIER2', 43.8256, 87.6168, 2, 4, 90, 'MEDIUM', '#B9512A', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '乌鲁木齐');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150018, '540100', 'LXA', '拉萨', '西藏', 'TIER3', 29.6525, 91.1721, 3, 5, 92, 'MEDIUM', '#7251C2', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '拉萨');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150019, '620100', 'LHW', '兰州', '甘肃', 'TIER2', 36.0611, 103.8343, 2, 3, 86, 'MEDIUM', '#B9512A', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '兰州');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150020, '630100', 'XNN', '西宁', '青海', 'TIER2', 36.6171, 101.7782, 2, 3, 86, 'MEDIUM', '#2865DA', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '西宁');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150021, '440100', 'CAN', '广州', '广东', 'TIER1', 23.1291, 113.2644, 2, 4, 94, 'HIGH', '#B9512A', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '广州');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150022, '440300', 'SZX', '深圳', '广东', 'TIER1', 22.5431, 114.0579, 2, 3, 91, 'HIGH', '#2865DA', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '深圳');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150023, '410300', 'LYA', '洛阳', '河南', 'TIER3', 34.6197, 112.4540, 2, 3, 90, 'MEDIUM', '#B9512A', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '洛阳');

INSERT INTO kb_city_profile (id, adcode, city_code, city_name, province, city_tier, latitude, longitude, recommended_days_min, recommended_days_max, popular_score, crowd_level, theme_color_hex, enabled, updated_at)
SELECT 150024, '341000', 'TXN', '黄山', '安徽', 'TIER3', 29.7147, 118.3375, 2, 3, 90, 'MEDIUM', '#087D68', TRUE, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_city_profile WHERE city_name = '黄山');

-- Seed Northeast primary transport hubs linked to kb_city_profile
INSERT INTO kb_city_hub (id, city_id, city_code, city_name, hub_name, hub_type, hub_tier, latitude, longitude, distance_to_center_km, metro_lines, metro_minutes, metro_cost, taxi_minutes, taxi_cost, recommended, enabled)
SELECT 151001, (SELECT id FROM kb_city_profile WHERE city_name = '哈尔滨' LIMIT 1), 'HRB', '哈尔滨', '哈尔滨西站', 'HSR', 'MAIN', 45.7064, 126.5784, 9.50, '地铁3号线', 28, 4.00, 22, 28.00, TRUE, TRUE
WHERE NOT EXISTS (SELECT 1 FROM kb_city_hub WHERE city_name = '哈尔滨' AND hub_name = '哈尔滨西站');

INSERT INTO kb_city_hub (id, city_id, city_code, city_name, hub_name, hub_type, hub_tier, latitude, longitude, distance_to_center_km, metro_lines, metro_minutes, metro_cost, taxi_minutes, taxi_cost, recommended, enabled)
SELECT 151002, (SELECT id FROM kb_city_profile WHERE city_name = '哈尔滨' LIMIT 1), 'HRB', '哈尔滨', '哈尔滨太平国际机场', 'AIRPORT', 'MAIN', 45.6234, 126.2503, 35.00, '机场大巴1号线', 55, 20.00, 48, 95.00, TRUE, TRUE
WHERE NOT EXISTS (SELECT 1 FROM kb_city_hub WHERE city_name = '哈尔滨' AND hub_name = '哈尔滨太平国际机场');

INSERT INTO kb_city_hub (id, city_id, city_code, city_name, hub_name, hub_type, hub_tier, latitude, longitude, distance_to_center_km, metro_lines, metro_minutes, metro_cost, taxi_minutes, taxi_cost, recommended, enabled)
SELECT 151003, (SELECT id FROM kb_city_profile WHERE city_name = '大连' LIMIT 1), 'DLC', '大连', '大连北站', 'HSR', 'MAIN', 39.0156, 121.6083, 12.00, '地铁1号线/2号线', 30, 5.00, 26, 35.00, TRUE, TRUE
WHERE NOT EXISTS (SELECT 1 FROM kb_city_hub WHERE city_name = '大连' AND hub_name = '大连北站');

INSERT INTO kb_city_hub (id, city_id, city_code, city_name, hub_name, hub_type, hub_tier, latitude, longitude, distance_to_center_km, metro_lines, metro_minutes, metro_cost, taxi_minutes, taxi_cost, recommended, enabled)
SELECT 151004, (SELECT id FROM kb_city_profile WHERE city_name = '大连' LIMIT 1), 'DLC', '大连', '大连周水子国际机场', 'AIRPORT', 'MAIN', 38.9657, 121.5386, 11.00, '地铁2号线', 25, 4.00, 22, 32.00, TRUE, TRUE
WHERE NOT EXISTS (SELECT 1 FROM kb_city_hub WHERE city_name = '大连' AND hub_name = '大连周水子国际机场');

INSERT INTO kb_city_hub (id, city_id, city_code, city_name, hub_name, hub_type, hub_tier, latitude, longitude, distance_to_center_km, metro_lines, metro_minutes, metro_cost, taxi_minutes, taxi_cost, recommended, enabled)
SELECT 151005, (SELECT id FROM kb_city_profile WHERE city_name = '沈阳' LIMIT 1), 'SHE', '沈阳', '沈阳北站', 'HSR', 'MAIN', 41.8172, 123.4342, 4.50, '地铁2号线/4号线', 18, 3.00, 15, 18.00, TRUE, TRUE
WHERE NOT EXISTS (SELECT 1 FROM kb_city_hub WHERE city_name = '沈阳' AND hub_name = '沈阳北站');

INSERT INTO kb_city_hub (id, city_id, city_code, city_name, hub_name, hub_type, hub_tier, latitude, longitude, distance_to_center_km, metro_lines, metro_minutes, metro_cost, taxi_minutes, taxi_cost, recommended, enabled)
SELECT 151006, (SELECT id FROM kb_city_profile WHERE city_name = '牡丹江' LIMIT 1), 'MDG', '牡丹江', '牡丹江站', 'HSR', 'MAIN', 44.5889, 129.6078, 3.00, '公交直达', 15, 2.00, 10, 12.00, TRUE, TRUE
WHERE NOT EXISTS (SELECT 1 FROM kb_city_hub WHERE city_name = '牡丹江' AND hub_name = '牡丹江站');

-- Seed Northeast cultural trip theme ("北国冰雪山海行")
INSERT INTO kb_trip_theme (id, theme_code, theme_name, subtitle, min_match_count, priority, accent_color, enabled)
SELECT 152001, 'NORTHEAST_SNOW_SEA', '北国冰雪山海行', '冰城雪乡与浪漫海滨串联', 2, 18, '#2865DA', TRUE
WHERE NOT EXISTS (SELECT 1 FROM kb_trip_theme WHERE theme_code = 'NORTHEAST_SNOW_SEA');

INSERT INTO kb_trip_theme_city (id, theme_id, city_id)
SELECT 152101, 152001, (SELECT id FROM kb_city_profile WHERE city_name = '哈尔滨' LIMIT 1)
WHERE NOT EXISTS (SELECT 1 FROM kb_trip_theme_city WHERE theme_id = 152001 AND city_id = (SELECT id FROM kb_city_profile WHERE city_name = '哈尔滨' LIMIT 1));

INSERT INTO kb_trip_theme_city (id, theme_id, city_id)
SELECT 152102, 152001, (SELECT id FROM kb_city_profile WHERE city_name = '牡丹江' LIMIT 1)
WHERE NOT EXISTS (SELECT 1 FROM kb_trip_theme_city WHERE theme_id = 152001 AND city_id = (SELECT id FROM kb_city_profile WHERE city_name = '牡丹江' LIMIT 1));

INSERT INTO kb_trip_theme_city (id, theme_id, city_id)
SELECT 152103, 152001, (SELECT id FROM kb_city_profile WHERE city_name = '大连' LIMIT 1)
WHERE NOT EXISTS (SELECT 1 FROM kb_trip_theme_city WHERE theme_id = 152001 AND city_id = (SELECT id FROM kb_city_profile WHERE city_name = '大连' LIMIT 1));
