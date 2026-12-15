-- V020: POI taxonomy (8 types), unified tag polarity/decay/context rules, POI-tag relations, and batch import audit
-- Strictly MySQL 8 & H2 compatible; all city/POI tables anchor on kb_city_profile(id)

-- 1. Upgrade kb_tag_dict to serve CITY, POI, and BOTH scopes with polarity, half-life decay, and context rules
ALTER TABLE kb_tag_dict ADD COLUMN scope VARCHAR(16) NOT NULL DEFAULT 'CITY';
ALTER TABLE kb_tag_dict ADD COLUMN polarity VARCHAR(24) NOT NULL DEFAULT 'POSITIVE';
ALTER TABLE kb_tag_dict ADD COLUMN default_score_delta DECIMAL(6, 2) NOT NULL DEFAULT 10.00;
ALTER TABLE kb_tag_dict ADD COLUMN decay_half_life_days INT NULL;
ALTER TABLE kb_tag_dict ADD COLUMN badge_color VARCHAR(24) NOT NULL DEFAULT 'emerald';
ALTER TABLE kb_tag_dict ADD COLUMN context_rules_json TEXT NULL;

-- 2. Upgrade kb_city_guide_entry with external_id, 8-type poi_type, best_time_slot, base_score, closed_rules_json, locked_fields_json
ALTER TABLE kb_city_guide_entry ADD COLUMN external_id VARCHAR(96) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN poi_type VARCHAR(32) NOT NULL DEFAULT 'SCENIC';
ALTER TABLE kb_city_guide_entry ADD COLUMN best_time_slot VARCHAR(24) NOT NULL DEFAULT 'ANY';
ALTER TABLE kb_city_guide_entry ADD COLUMN base_score DECIMAL(6, 2) NOT NULL DEFAULT 60.00;
ALTER TABLE kb_city_guide_entry ADD COLUMN closed_rules_json TEXT NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN locked_fields_json TEXT NULL;

CREATE INDEX idx_kb_guide_external_id ON kb_city_guide_entry (external_id);
CREATE INDEX idx_kb_guide_poi_type ON kb_city_guide_entry (city_id, poi_type, enabled);

-- Backfill existing kb_city_guide_entry rows into the 8-type taxonomy
UPDATE kb_city_guide_entry SET poi_type = 'ANCHOR', best_time_slot = 'ANY' WHERE category = 'HOTEL_ZONE';
UPDATE kb_city_guide_entry SET poi_type = 'FOOD_LANDMARK', best_time_slot = 'DINNER' WHERE category = 'FOOD';
UPDATE kb_city_guide_entry SET poi_type = 'CULTURE', best_time_slot = 'MORNING' WHERE category = 'SPOT' AND (title LIKE '%博物%' OR title LIKE '%美术馆%' OR title LIKE '%纪念馆%' OR title LIKE '%故宫%' OR title LIKE '%遗址%');
UPDATE kb_city_guide_entry SET poi_type = 'PARK', best_time_slot = 'AFTERNOON' WHERE category = 'SPOT' AND (title LIKE '%公园%' OR title LIKE '%植物园%' OR title LIKE '%湿地%' OR title LIKE '%湖%');
UPDATE kb_city_guide_entry SET poi_type = 'DISTRICT', best_time_slot = 'EVENING' WHERE category = 'SPOT' AND (title LIKE '%老街%' OR title LIKE '%古镇%' OR title LIKE '%巷%' OR title LIKE '%步行街%' OR title LIKE '%街区%' OR title LIKE '%夜市%');

-- 3. Add poi_type and tags_json to plan_item so iOS renders grounded POI tags/badges directly
ALTER TABLE plan_item ADD COLUMN poi_type VARCHAR(32) NULL;
ALTER TABLE plan_item ADD COLUMN tags_json TEXT NULL;

-- 4. Create kb_poi_tag_rel (POI <-> Tag many-to-many with time window, decay refresh timestamp, and admin lock)
CREATE TABLE kb_poi_tag_rel (
    id BIGINT PRIMARY KEY,
    poi_id BIGINT NOT NULL,
    tag_id BIGINT NOT NULL,
    base_weight DECIMAL(6, 2) NULL,
    valid_from DATE NULL,
    valid_until DATE NULL,
    last_refreshed_at TIMESTAMP NOT NULL,
    source VARCHAR(24) NOT NULL DEFAULT 'SEED',
    locked_by_admin BOOLEAN NOT NULL DEFAULT FALSE,
    note VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE UNIQUE INDEX uk_kb_poi_tag_rel ON kb_poi_tag_rel (poi_id, tag_id);
CREATE INDEX idx_kb_poi_tag_rel_tag ON kb_poi_tag_rel (tag_id);

-- 5. Create kb_import_batch & kb_import_batch_item for safe JSON/Excel/CSV batch import audit & rollback
CREATE TABLE kb_import_batch (
    id BIGINT PRIMARY KEY,
    batch_no VARCHAR(48) NOT NULL,
    format VARCHAR(16) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    merge_mode VARCHAR(16) NOT NULL DEFAULT 'PATCH',
    operator_id BIGINT NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'COMMITTED',
    total_rows INT NOT NULL DEFAULT 0,
    inserted_count INT NOT NULL DEFAULT 0,
    updated_count INT NOT NULL DEFAULT 0,
    skipped_count INT NOT NULL DEFAULT 0,
    failed_count INT NOT NULL DEFAULT 0,
    summary_json TEXT NULL,
    created_at TIMESTAMP NOT NULL,
    rolled_back_at TIMESTAMP NULL
);

CREATE UNIQUE INDEX uk_kb_import_batch_no ON kb_import_batch (batch_no);

CREATE TABLE kb_import_batch_item (
    id BIGINT PRIMARY KEY,
    batch_id BIGINT NOT NULL,
    row_index INT NOT NULL,
    action VARCHAR(24) NOT NULL,
    poi_id BIGINT NULL,
    city_name VARCHAR(64) NULL,
    poi_title VARCHAR(128) NULL,
    before_snapshot_json TEXT NULL,
    after_snapshot_json TEXT NULL,
    message VARCHAR(500) NULL
);

CREATE INDEX idx_kb_import_batch_item_batch ON kb_import_batch_item (batch_id);

-- 6. Seed comprehensive POI tags with polarity, half-life decay, and context-aware scoring rules
INSERT INTO kb_tag_dict (id, tag_code, tag_name, category, scope, polarity, default_score_delta, decay_half_life_days, badge_color, is_dynamic, synonyms_json, context_rules_json, enabled, created_at) VALUES
(18101, 'GRADE_5A', '5A景区', 'LEVEL', 'POI', 'POSITIVE', 18.00, NULL, 'emerald', FALSE, '["5A","5A级","国家5A"]', NULL, TRUE, CURRENT_TIMESTAMP),
(18102, 'GRADE_4A', '4A景区', 'LEVEL', 'POI', 'POSITIVE', 10.00, NULL, 'emerald', FALSE, '["4A","4A级","国家4A"]', NULL, TRUE, CURRENT_TIMESTAMP),
(18103, 'MUST_VISIT', '必去地标', 'LEVEL', 'POI', 'POSITIVE', 20.00, NULL, 'emerald', FALSE, '["必去","核心地标","头牌"]', NULL, TRUE, CURRENT_TIMESTAMP),
(18104, 'INDOOR', '室内', 'SPACE', 'POI', 'POSITIVE', 6.00, NULL, 'sky', FALSE, '["室内","展馆","不怕晒","不怕雨"]', '[{"when":{"weather":["RAIN","SNOW","EXTREME_HEAT","EXTREME_COLD"]},"scoreDelta":25,"badge":"雨雪优选"}]', TRUE, CURRENT_TIMESTAMP),
(18105, 'OUTDOOR_SCENIC', '露天自然', 'SPACE', 'POI', 'NEUTRAL', 4.00, NULL, 'sky', FALSE, '["露天","室外","爬山","徒步"]', '[{"when":{"weather":["RAIN","SNOW"]},"scoreDelta":-25,"badge":"雨天慎选"},{"when":{"weather":["CLEAR"]},"scoreDelta":12}]', TRUE, CURRENT_TIMESTAMP),
(18106, 'FOOD_CHECKIN', '网红餐饮', 'FOOD', 'POI', 'NEUTRAL', 8.00, 90, 'amber', TRUE, '["网红餐厅","必吃","老字号","美食打卡"]', '[{"when":{"timeSlot":["LUNCH","DINNER","NIGHT"]},"scoreDelta":30,"badge":"饭点推荐"},{"when":{"timeSlot":["MORNING","AFTERNOON"]},"scoreDelta":-20}]', TRUE, CURRENT_TIMESTAMP),
(18107, 'NIGHT_VIEW', '夜景佳', 'TIME', 'POI', 'POSITIVE', 10.00, NULL, 'sky', FALSE, '["夜景","灯光秀","夜市","夜游"]', '[{"when":{"timeSlot":["EVENING","NIGHT"]},"scoreDelta":28,"badge":"夜景优选"},{"when":{"timeSlot":["MORNING","LUNCH"]},"scoreDelta":-30}]', TRUE, CURRENT_TIMESTAMP),
(18108, 'SUNSET_SPOT', '日落机位', 'TIME', 'POI', 'POSITIVE', 10.00, NULL, 'amber', FALSE, '["日落","夕阳","落日","晚霞"]', '[{"when":{"timeSlot":["EVENING"]},"scoreDelta":30,"badge":"日落优选"},{"when":{"timeSlot":["MORNING"]},"scoreDelta":-20}]', TRUE, CURRENT_TIMESTAMP),
(18109, 'VIRAL_CHECKIN', '网红打卡', 'TREND', 'POI', 'POSITIVE', 22.00, 60, 'amber', TRUE, '["网红","爆火","小红书","出片","机位"]', NULL, TRUE, CURRENT_TIMESTAMP),
(18110, 'NEED_RESERVE', '需预约', 'SERVICE', 'POI', 'NEUTRAL', 0.00, NULL, 'slate', FALSE, '["预约","抢票","实名预约"]', NULL, TRUE, CURRENT_TIMESTAMP),
(18111, 'FREE_ENTRY', '免费开放', 'SERVICE', 'POI', 'POSITIVE', 8.00, NULL, 'emerald', FALSE, '["免费","免票","零门票"]', '[{"when":{"traveler":["BUDGET"]},"scoreDelta":15,"badge":"免费"}]', TRUE, CURRENT_TIMESTAMP),
(18112, 'KID_FRIENDLY', '亲子友好', 'AUDIENCE', 'POI', 'NEUTRAL', 5.00, NULL, 'sky', FALSE, '["亲子","带娃","儿童"]', '[{"when":{"traveler":["FAMILY_KIDS"]},"scoreDelta":22,"badge":"亲子优选"}]', TRUE, CURRENT_TIMESTAMP),
(18113, 'BLOOM_SPRING', '春季赏花', 'SEASON', 'POI', 'POSITIVE', 8.00, NULL, 'emerald', TRUE, '["赏花","樱花","桃花","油菜花","郁金香"]', '[{"when":{"season":["SPRING"]},"scoreDelta":28,"badge":"当季赏花"},{"when":{"season":["SUMMER","AUTUMN","WINTER"]},"scoreDelta":-25}]', TRUE, CURRENT_TIMESTAMP),
(18114, 'AUTUMN_FOLIAGE', '秋色红叶', 'SEASON', 'POI', 'POSITIVE', 8.00, NULL, 'amber', TRUE, '["红叶","银杏","秋景","彩林"]', '[{"when":{"season":["AUTUMN"]},"scoreDelta":28,"badge":"当季秋色"},{"when":{"season":["SPRING","SUMMER","WINTER"]},"scoreDelta":-20}]', TRUE, CURRENT_TIMESTAMP),
(18115, 'LONG_QUEUE', '排队久', 'RISK', 'POI', 'NEGATIVE_SOFT', -12.00, 90, 'rose', TRUE, '["排队","人多","拥挤"]', '[{"when":{"calendar":["NATIONAL_HOLIDAY","WEEKEND"]},"scoreDelta":-18,"badge":"节假排长队"}]', TRUE, CURRENT_TIMESTAMP),
(18116, 'OVER_COMMERCIAL', '商业化重', 'RISK', 'POI', 'NEGATIVE_SOFT', -15.00, NULL, 'rose', FALSE, '["商业化","坑","同质化"]', NULL, TRUE, CURRENT_TIMESTAMP),
(18117, 'HOLIDAY_CROWDED', '节假爆满', 'RISK', 'POI', 'NEGATIVE_SOFT', -5.00, NULL, 'rose', FALSE, '["节假日人多","爆满","限流"]', '[{"when":{"calendar":["NATIONAL_HOLIDAY"]},"scoreDelta":-22,"badge":"节假人多"}]', TRUE, CURRENT_TIMESTAMP),
(18118, 'PARTIAL_RENOVATION', '局部围挡', 'RISK', 'POI', 'NEGATIVE_SOFT', -14.00, 45, 'rose', TRUE, '["围挡","修缮中","部分施工"]', NULL, TRUE, CURRENT_TIMESTAMP),
(18119, 'TEMP_CLOSED', '临时闭馆', 'BLOCK', 'POI', 'HARD_BLOCK', -999.00, NULL, 'rose', TRUE, '["闭馆","暂停开放","临时关闭"]', NULL, TRUE, CURRENT_TIMESTAMP),
(18120, 'SEASONAL_CLOSED', '季节封山', 'BLOCK', 'POI', 'HARD_BLOCK', -999.00, NULL, 'rose', TRUE, '["封山","冬季关闭","汛期关闭"]', NULL, TRUE, CURRENT_TIMESTAMP),
(18121, 'PERMANENT_CLOSED', '已停业', 'BLOCK', 'POI', 'HARD_BLOCK', -999.00, NULL, 'rose', FALSE, '["停业","倒闭","永久关闭"]', NULL, TRUE, CURRENT_TIMESTAMP);

-- Backfill initial POI tags for existing CULTURE/PARK/DISTRICT/FOOD_LANDMARK entries
INSERT INTO kb_poi_tag_rel (id, poi_id, tag_id, base_weight, last_refreshed_at, source, locked_by_admin, created_at, updated_at)
SELECT 5000000 + e.id, e.id, 18104, NULL, CURRENT_TIMESTAMP, 'SEED', FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_guide_entry e WHERE e.poi_type = 'CULTURE';

INSERT INTO kb_poi_tag_rel (id, poi_id, tag_id, base_weight, last_refreshed_at, source, locked_by_admin, created_at, updated_at)
SELECT 5100000 + e.id, e.id, 18106, NULL, CURRENT_TIMESTAMP, 'SEED', FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_guide_entry e WHERE e.poi_type = 'FOOD_LANDMARK';

INSERT INTO kb_poi_tag_rel (id, poi_id, tag_id, base_weight, last_refreshed_at, source, locked_by_admin, created_at, updated_at)
SELECT 5200000 + e.id, e.id, 18107, NULL, CURRENT_TIMESTAMP, 'SEED', FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM kb_city_guide_entry e WHERE e.poi_type = 'DISTRICT';
