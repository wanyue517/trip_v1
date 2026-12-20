-- V049: Seed hard constraints (Monday closures, advance reservations, night lighting tips) for top Chinese landmarks
--       and enrich popular cities with local FOOD_LANDMARK / Citywalk DISTRICT entries for NEARBY_ALT zone exploration.

-- 1. National & provincial museums: Monday closure + advance reservation rules
UPDATE kb_city_guide_entry
SET closed_weekdays = 'MON',
    reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 7),
    booking_difficulty = 'HARD',
    booking_channel = '故宫博物院小程序',
    pitfall_warning = '周一闭馆，需提前7天20:00抢票'
WHERE enabled = 1 AND city_name = '北京' AND title LIKE '%故宫%';

UPDATE kb_city_guide_entry
SET closed_weekdays = 'MON',
    reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 7),
    booking_difficulty = 'HARD',
    booking_channel = '国家博物馆小程序',
    pitfall_warning = '周一闭馆，提前7天17:00放票'
WHERE enabled = 1 AND city_name = '北京' AND title LIKE '%国家博物馆%';

UPDATE kb_city_guide_entry
SET closed_weekdays = 'MON',
    reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 5),
    booking_difficulty = 'HARD',
    booking_channel = '陕西历史博物馆公众号',
    pitfall_warning = '周一闭馆，提前5天整点抢票'
WHERE enabled = 1 AND city_name = '西安' AND (title LIKE '%陕西历史博物馆%' OR title LIKE '%陕历博%');

UPDATE kb_city_guide_entry
SET reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 3),
    booking_difficulty = 'MEDIUM',
    booking_channel = '秦始皇帝陵博物院公众号',
    pitfall_warning = '需实名预约购票，建议上午早入园避开旅行团'
WHERE enabled = 1 AND city_name = '西安' AND title LIKE '%兵马俑%';

UPDATE kb_city_guide_entry
SET closed_weekdays = 'MON',
    reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 7),
    booking_difficulty = 'HARD',
    booking_channel = '南京博物院小程序',
    pitfall_warning = '周一闭馆，提前7天18:00放票'
WHERE enabled = 1 AND city_name = '南京' AND title LIKE '%南京博物院%';

UPDATE kb_city_guide_entry
SET closed_weekdays = 'MON',
    reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 3),
    booking_difficulty = 'MEDIUM',
    booking_channel = '重庆中国三峡博物馆公众号',
    pitfall_warning = '周一闭馆，免费但需提前预约'
WHERE enabled = 1 AND city_name = '重庆' AND title LIKE '%三峡博物馆%';

UPDATE kb_city_guide_entry
SET closed_weekdays = 'MON',
    reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 7),
    booking_difficulty = 'HARD',
    booking_channel = '苏州博物馆全预约小程序',
    pitfall_warning = '周一闭馆，本馆需提前7天预约'
WHERE enabled = 1 AND city_name = '苏州' AND title LIKE '%苏州博物馆%';

UPDATE kb_city_guide_entry
SET reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 5),
    booking_difficulty = 'HARD',
    booking_channel = '三星堆博物馆小程序',
    pitfall_warning = '需提前5天20:00抢票，现场不售票'
WHERE enabled = 1 AND title LIKE '%三星堆%';

UPDATE kb_city_guide_entry
SET closed_weekdays = 'MON',
    reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 5),
    booking_difficulty = 'HARD',
    booking_channel = '湖北省博物馆公众号',
    pitfall_warning = '周一闭馆，提前5天预约越王勾践剑展馆'
WHERE enabled = 1 AND city_name = '武汉' AND title LIKE '%湖北省博物馆%';

UPDATE kb_city_guide_entry
SET closed_weekdays = 'MON',
    reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 7),
    booking_difficulty = 'HARD',
    booking_channel = '湖南博物院公众号',
    pitfall_warning = '周一闭馆，提前7天20:00抢票'
WHERE enabled = 1 AND city_name = '长沙' AND (title LIKE '%湖南博物院%' OR title LIKE '%湖南省博物馆%');

UPDATE kb_city_guide_entry
SET closed_weekdays = 'MON',
    reservation_required = 1,
    booking_lead_days = GREATEST(booking_lead_days, 3),
    booking_difficulty = 'MEDIUM',
    booking_channel = '官方公众号预约',
    pitfall_warning = '周一闭馆，免费参观需提前实名预约'
WHERE enabled = 1
  AND (title LIKE '%博物馆%' OR title LIKE '%博物院%' OR title LIKE '%美术馆%')
  AND (closed_weekdays IS NULL OR closed_weekdays = '');

-- 2. Iconic night landmarks: explicit lighting & best-hour tips
UPDATE kb_city_guide_entry
SET pitfall_warning = '19:30后亮灯最出片，傍晚前往最佳'
WHERE enabled = 1 AND city_name = '重庆' AND title LIKE '%洪崖洞%'
  AND (pitfall_warning IS NULL OR pitfall_warning = '');

UPDATE kb_city_guide_entry
SET pitfall_warning = '19:00后亮灯演艺开始，白天不建议专程前往'
WHERE enabled = 1 AND city_name = '西安' AND title LIKE '%大唐不夜城%'
  AND (pitfall_warning IS NULL OR pitfall_warning = '');

UPDATE kb_city_guide_entry
SET pitfall_warning = '19:00-22:00陆家嘴亮灯，日落前抵达最佳'
WHERE enabled = 1 AND city_name = '上海' AND title LIKE '%外滩%'
  AND (pitfall_warning IS NULL OR pitfall_warning = '');

UPDATE kb_city_guide_entry
SET pitfall_warning = '18:30后亮灯画舫出片，建议傍晚逛吃'
WHERE enabled = 1 AND city_name = '南京' AND title LIKE '%夫子庙%'
  AND (pitfall_warning IS NULL OR pitfall_warning = '');

-- 3. Enrich Chongqing & Xi'an & Chengdu & Beijing & Shanghai with curated FOOD_LANDMARK / Citywalk nearby alternatives
INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, pitfall_warning, created_at, updated_at)
SELECT 680101, c.id, c.city_code, c.city_name, 'FOOD', 'FOOD_LANDMARK', '八一好吃街与较场口夜市',
       '渝中核心地道小吃聚落，酸辣粉、山城小汤圆与老火锅云集', 'EVENING', 'ALL_DAY', 75,
       '人均¥45', '10:00-23:00', 29.5567, 106.5768, 90.0, 'AUTO_PLAN', 1, 1, 'CURATED_V049', '紧邻解放碑，步行3分钟可达', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%八一好吃街%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, pitfall_warning, created_at, updated_at)
SELECT 680102, c.id, c.city_code, c.city_name, 'SPOT', 'DISTRICT', '山城巷传统风貌区',
       '悬崖老梯坎与江景茶馆，比十八梯更安静的本地Citywalk老街', 'AFTERNOON', 'NIGHT_BONUS', 90,
       '免费开放', '全天开放', 29.5508, 106.5665, 91.0, 'AUTO_PLAN', 1, 1, 'CURATED_V049', '建议从上往下走省体力', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%山城巷%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, pitfall_warning, created_at, updated_at)
SELECT 680103, c.id, c.city_code, c.city_name, 'FOOD', 'FOOD_LANDMARK', '戴家巷崖壁步道与咖啡街',
       '紧邻洪崖洞的宝藏猫猫巷，集崖壁步道、特色咖啡馆与老火锅于一体', 'AFTERNOON', 'ALL_DAY', 75,
       '人均¥40', '全天开放', 29.5632, 106.5784, 90.0, 'AUTO_PLAN', 1, 1, 'CURATED_V049', '拍洪崖洞侧面全景的绝佳机位', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%戴家巷%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, pitfall_warning, created_at, updated_at)
SELECT 680104, c.id, c.city_code, c.city_name, 'FOOD', 'FOOD_LANDMARK', '洒金桥与大皮院本地美食街',
       '西安本地人常去的碳水天堂，肉丸胡辣汤、泡馍与甄糕扎堆', 'MORNING', 'ALL_DAY', 90,
       '人均¥35', '07:00-22:00', 34.2655, 108.9324, 92.0, 'AUTO_PLAN', 1, 1, 'CURATED_V049', '比回民街主街更地道且人少', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '西安'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '西安' AND e.enabled = 1 AND e.title LIKE '%洒金桥%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, pitfall_warning, created_at, updated_at)
SELECT 680105, c.id, c.city_code, c.city_name, 'FOOD', 'FOOD_LANDMARK', '建设路与奎星楼街小吃聚落',
       '成都人气烟火气美食街，烤脑花、蛋烘糕与冒烤鸭一站打卡', 'EVENING', 'ALL_DAY', 90,
       '人均¥50', '11:00-23:00', 30.6691, 104.0558, 91.0, 'AUTO_PLAN', 1, 1, 'CURATED_V049', '傍晚18点后最热闹，注意避开高峰排队', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '成都'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '成都' AND e.enabled = 1 AND e.title LIKE '%奎星楼%');
