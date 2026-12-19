-- V045: Enrich Chongqing urban core AUTO_PLAN POIs so multi-day itineraries have rich downtown landmarks
--       (in addition to distant 5A day-trips like Wulong & Dazu), and promote existing curated urban entries.

-- Promote existing Chongqing urban classics if already in DB under SEARCH_ONLY
UPDATE kb_city_guide_entry
SET recommend_tier = 'AUTO_PLAN', base_score = GREATEST(base_score, 88)
WHERE enabled = 1 AND city_name = '重庆'
  AND (title LIKE '%磁器口%' OR title LIKE '%长江索道%' OR title LIKE '%三峡博物馆%'
       OR title LIKE '%十八梯%' OR title LIKE '%白公馆%' OR title LIKE '%渣滓洞%'
       OR title LIKE '%朝天门%' OR title LIKE '%南山一棵树%' OR title LIKE '%观音桥%');

-- Insert missing Chongqing urban core classics (idempotent by city_name + title check, MySQL & H2 compatible)
INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, created_at, updated_at)
SELECT 679001, c.id, c.city_code, c.city_name, 'SPOT', 'DISTRICT', '磁器口古镇',
       '千年巴渝水陆古镇，青石板老街与麻花茶馆云集', 'AFTERNOON', 'ALL_DAY', 150,
       '免费入园', '全天开放', 29.5803, 106.4501, 93.0, 'AUTO_PLAN', 1, 1, 'CURATED_V045', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%磁器口%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, created_at, updated_at)
SELECT 679002, c.id, c.city_code, c.city_name, 'SPOT', 'EXPERIENCE', '长江索道',
       '山城标志性空中走廊，横跨长江俯瞰渝中半岛与两江交汇', 'AFTERNOON', 'NIGHT_BONUS', 90,
       '单程¥20 / 往返¥30', '08:00-22:00', 29.5563, 106.5872, 94.0, 'AUTO_PLAN', 1, 1, 'CURATED_V045', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%长江索道%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, created_at, updated_at)
SELECT 679003, c.id, c.city_code, c.city_name, 'SPOT', 'DISTRICT', '十八梯传统风貌区',
       '老重庆上下半城阶梯记忆，吊脚楼茶馆与山城夜景打卡地', 'EVENING', 'NIGHT_BONUS', 120,
       '免费开放', '全天开放（19:00后亮灯）', 29.5528, 106.5718, 92.0, 'AUTO_PLAN', 1, 1, 'CURATED_V045', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%十八梯%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, created_at, updated_at)
SELECT 679004, c.id, c.city_code, c.city_name, 'SPOT', 'CULTURE', '重庆中国三峡博物馆与人民大礼堂',
       '国家一级博物馆，巴蜀文明与三峡移民历史，正对重庆标志性人民大礼堂', 'MORNING', 'DAY_ONLY', 150,
       '免费需预约', '09:00-17:00（周一闭馆）', 29.5619, 106.5505, 93.0, 'AUTO_PLAN', 1, 1, 'CURATED_V045', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%三峡博物馆%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, created_at, updated_at)
SELECT 679005, c.id, c.city_code, c.city_name, 'SPOT', 'LANDMARK', '朝天门来福士与两江交汇广场',
       '嘉陵江与长江交汇地标，俯瞰两江夜景与魔幻立体城市天际线', 'EVENING', 'NIGHT_BONUS', 120,
       '广场免费', '全天开放', 29.5665, 106.5877, 91.0, 'AUTO_PLAN', 1, 1, 'CURATED_V045', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%来福士%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, created_at, updated_at)
SELECT 679006, c.id, c.city_code, c.city_name, 'SPOT', 'SCENIC', '南滨路与弹子石老街夜景',
       '隔江正对渝中半岛与来福士全景，晚风江景与老街漫步俱佳', 'NIGHT', 'NIGHT_ONLY', 120,
       '免费开放', '18:00-22:30最佳', 29.5752, 106.5978, 91.0, 'AUTO_PLAN', 1, 1, 'CURATED_V045', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%弹子石%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, created_at, updated_at)
SELECT 679007, c.id, c.city_code, c.city_name, 'SPOT', 'CULTURE', '白公馆与渣滓洞红岩景区',
       '歌乐山红岩历史遗址，顺路紧邻磁器口古镇，适合半日文化线', 'MORNING', 'DAY_ONLY', 120,
       '免费需预约', '09:00-17:00', 29.5738, 106.4328, 90.0, 'AUTO_PLAN', 1, 1, 'CURATED_V045', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%白公馆%');

INSERT INTO kb_city_guide_entry
  (id, city_id, city_code, city_name, category, poi_type, title, summary, best_time_slot, daytime_viability, duration_min,
   ticket_info, open_hours_status, latitude, longitude, base_score, recommend_tier, recommended, enabled, source, created_at, updated_at)
SELECT 679008, c.id, c.city_code, c.city_name, 'SPOT', 'DISTRICT', '观音桥步行街与北仓文创街区',
       '重庆人气商圈与老仓库文艺街区，美食夜市与城市打卡地标', 'EVENING', 'NIGHT_BONUS', 120,
       '免费开放', '10:00-22:30', 29.5754, 106.5333, 89.0, 'AUTO_PLAN', 1, 1, 'CURATED_V045', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_profile c
WHERE c.city_name = '重庆'
  AND NOT EXISTS (SELECT 1 FROM kb_city_guide_entry e WHERE e.city_name = '重庆' AND e.enabled = 1 AND e.title LIKE '%观音桥%');
