-- V041: Itinerary V2 metadata (recommend_tier, daytime_viability, departure_habit, traveler_tags),
--       OSM source tiering, Huashan anchor_name cleanup, and nationwide cross-source POI deduplication.

ALTER TABLE kb_city_guide_entry ADD COLUMN recommend_tier VARCHAR(24) NOT NULL DEFAULT 'AUTO_PLAN';
ALTER TABLE kb_city_guide_entry ADD COLUMN daytime_viability VARCHAR(24) NOT NULL DEFAULT 'ALL_DAY';
ALTER TABLE sys_user ADD COLUMN departure_habit VARCHAR(24) NOT NULL DEFAULT 'STANDARD';
ALTER TABLE trip ADD COLUMN traveler_tags_json VARCHAR(512) NULL;

-- 1. Fix misclassified 5A on Chongming Science Museum
UPDATE kb_city_guide_entry
SET scenic_level = 'NONE', base_score = 71.00, recommend_tier = 'SEARCH_ONLY'
WHERE id = 700100 AND source = 'OSM_T1';

-- 2. Isolate unverified OSM_T1 rows to SEARCH_ONLY (still searchable in App manual search, never auto-scheduled)
UPDATE kb_city_guide_entry
SET recommend_tier = 'SEARCH_ONLY'
WHERE source = 'OSM_T1';

-- Keep verified 5A/4A parks & historic sites in OSM_T1 eligible for AUTO_PLAN (excluding local theaters/tech halls)
UPDATE kb_city_guide_entry
SET recommend_tier = 'AUTO_PLAN'
WHERE source = 'OSM_T1'
  AND scenic_level IN ('5A', '4A')
  AND poi_type IN ('SCENIC', 'DISTRICT', 'PARK', 'CULTURE')
  AND title NOT LIKE '%科技馆%'
  AND title NOT LIKE '%剧院%'
  AND title NOT LIKE '%剧场%';

-- 3. Backfill daytime_viability directly into DB (eliminates runtime keyword hacks)
UPDATE kb_city_guide_entry
SET daytime_viability = 'DAY_ONLY'
WHERE poi_type IN ('SCENIC', 'CULTURE', 'PARK')
  AND best_time_slot IN ('MORNING', 'AFTERNOON');

UPDATE kb_city_guide_entry
SET daytime_viability = 'NIGHT_BONUS'
WHERE best_time_slot IN ('NIGHT', 'EVENING');

UPDATE kb_city_guide_entry
SET daytime_viability = 'NIGHT_ONLY'
WHERE (best_time_slot IN ('NIGHT', 'EVENING') AND poi_type = 'EXPERIENCE')
   OR title LIKE '%不夜城%'
   OR title LIKE '%夜市%'
   OR title LIKE '%夜游%'
   OR title LIKE '%灯光秀%'
   OR title LIKE '%灯会%'
   OR title LIKE '%彩灯%'
   OR title LIKE '%暗夜%'
   OR title LIKE '%观星%'
   OR title LIKE '%亮灯%'
   OR title LIKE '%实景演艺%'
   OR title LIKE '%大剧院%'
   OR title LIKE '%剧场%'
   OR title LIKE '%戏院%'
   OR title LIKE '%音乐厅%';

-- 4. Fix wrong anchor_name='华山' on non-Huashan mountains
UPDATE kb_city_guide_entry SET anchor_name = '九华山' WHERE id = 634196;
UPDATE kb_city_guide_entry SET anchor_name = '西九华山' WHERE id = 654074;
UPDATE kb_city_guide_entry SET anchor_name = '东华山' WHERE id = 674019;
UPDATE kb_city_guide_entry SET anchor_name = '少华山' WHERE id = 684024;

-- 5. Archive verified nationwide cross-source duplicate POIs (preserving curated BATCH_* canonical rows)
UPDATE kb_city_guide_entry
SET enabled = 0, status = 'MERGED', recommend_tier = 'SEARCH_ONLY'
WHERE id IN (
    253837340804569, -- 三亚: 亚龙湾国家旅游度假区 (dup of 664183)
    950046,          -- 三明: 泰宁风景旅游区 (dup of 644016)
    950199,          -- 南京: 钟山风景名胜区-中山陵园风景区 (dup of 634006)
    701572,          -- 南充: 朱德同志故居纪念馆 (dup of 674057)
    253837256132051, -- 哈尔滨: 侵华日军第七三一部队遗址 (dup of 624120)
    950051,          -- 嘉峪关: 嘉峪关文物景区 (dup of 684056)
    253837256074701, -- 大理: 大理古城国家级旅游度假区 (dup of 674217)
    950349,          -- 大理: 崇圣寺三塔文化旅游区 (dup of 674217)
    706116,          -- 张家界: 武陵源风景名胜区 (dup of 654211)
    950182,          -- 无锡: 中央电视台无锡影视基地三国水浒景区 (dup of 634015)
    950274,          -- 济宁: 曲阜明故城（三孔）旅游区 (dup of 644136)
    950235,          -- 盘锦: 红海滩风景廊道景区 (dup of 624053)
    950208,          -- 苏州: 周庄古镇景区 (dup of 634029)
    706978,          -- 西安: 秦始皇兵马俑博物馆 (dup of 684001)
    950287,          -- 运城: 运城关公故里文化旅游景区 (dup of 614101)
    950170,          -- 长沙: 岳麓山—橘子洲旅游区 (dup of 654176)
    950061,          -- 阳江: 海陵岛大角湾海上丝路旅游区 (dup of 664071)
    950089,          -- 黔南: 荔波樟江景区 (dup of 674151)
    950038           -- 龙岩: 土楼永定 (dup of 644036)
);

-- 6. Seed traveler-suitability dictionary tags (idempotent for MySQL & H2)
INSERT INTO kb_tag_dict (id, tag_code, tag_name, category, is_dynamic, scope, polarity, default_score_delta, decay_half_life_days, badge_color, context_rules_json, enabled, created_at)
SELECT 9101, 'HIGH_THRILL', '高刺激项目', 'SUITABILITY', 0, 'POI', 'NEUTRAL', 0.00, NULL, 'rose',
       '[{"when":{"traveler":["SENIOR"]},"scoreDelta":-35,"badge":"长辈慎选"}]',
       1, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_tag_dict WHERE tag_code = 'HIGH_THRILL');

INSERT INTO kb_tag_dict (id, tag_code, tag_name, category, is_dynamic, scope, polarity, default_score_delta, decay_half_life_days, badge_color, context_rules_json, enabled, created_at)
SELECT 9102, 'SENIOR_FRIENDLY', '长辈友好', 'SUITABILITY', 0, 'POI', 'POSITIVE', 6.00, NULL, 'emerald',
       '[{"when":{"traveler":["SENIOR"]},"scoreDelta":20,"badge":"长辈优选"}]',
       1, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM kb_tag_dict WHERE tag_code = 'SENIOR_FRIENDLY');
