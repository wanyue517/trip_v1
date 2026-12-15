-- V018: Dynamic city tag graph, Chinese holiday calendar, and 7-day city weather forecast cache
-- Strictly MySQL 8 & H2 compatible; all city-scoped tables link to kb_city_profile(id)

CREATE TABLE kb_tag_dict (
    id BIGINT PRIMARY KEY,
    tag_code VARCHAR(48) NOT NULL,
    tag_name VARCHAR(64) NOT NULL,
    category VARCHAR(32) NOT NULL,
    is_dynamic BOOLEAN NOT NULL DEFAULT FALSE,
    synonyms_json TEXT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL
);

CREATE UNIQUE INDEX uk_kb_tag_dict_code ON kb_tag_dict (tag_code);

CREATE TABLE kb_city_tag_rel (
    id BIGINT PRIMARY KEY,
    city_id BIGINT NOT NULL,
    tag_id BIGINT NOT NULL,
    base_weight DECIMAL(5, 2) NOT NULL DEFAULT 1.00,
    dynamic_score DECIMAL(5, 2) NOT NULL DEFAULT 0.00,
    accept_count INT NOT NULL DEFAULT 0,
    skip_count INT NOT NULL DEFAULT 0,
    source VARCHAR(24) NOT NULL DEFAULT 'SEED',
    updated_at TIMESTAMP NOT NULL
);

CREATE UNIQUE INDEX uk_kb_city_tag_rel ON kb_city_tag_rel (city_id, tag_id);
CREATE INDEX idx_kb_city_tag_rel_tag ON kb_city_tag_rel (tag_id, base_weight);

CREATE TABLE kb_holiday_calendar (
    id BIGINT PRIMARY KEY,
    holiday_year INT NOT NULL,
    holiday_code VARCHAR(32) NOT NULL,
    holiday_name VARCHAR(64) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    total_days INT NOT NULL
);

CREATE UNIQUE INDEX uk_kb_holiday_year_code ON kb_holiday_calendar (holiday_year, holiday_code);

CREATE TABLE kb_city_weather_daily (
    id BIGINT PRIMARY KEY,
    city_id BIGINT NOT NULL,
    forecast_date DATE NOT NULL,
    weather_code INT NOT NULL DEFAULT 0,
    weather_text VARCHAR(64) NOT NULL,
    temp_min DECIMAL(5, 1) NULL,
    temp_max DECIMAL(5, 1) NULL,
    precip_mm DECIMAL(6, 1) NULL,
    snowfall_cm DECIMAL(6, 1) NULL,
    wind_kph DECIMAL(5, 1) NULL,
    source VARCHAR(32) NOT NULL DEFAULT 'OPEN_METEO',
    updated_at TIMESTAMP NOT NULL
);

CREATE UNIQUE INDEX uk_kb_city_weather_daily ON kb_city_weather_daily (city_id, forecast_date);
CREATE INDEX idx_kb_city_weather_date ON kb_city_weather_daily (forecast_date);

-- Seed core tag dictionary (14 foundational dimensions)
INSERT INTO kb_tag_dict (id, tag_code, tag_name, category, is_dynamic, synonyms_json, enabled, created_at) VALUES
(18001, 'COASTAL', '沿海海滨', 'GEO', FALSE, '["海边","沿海","看海","海滨","海岛","沙滩","吹海风","海岸线"]', TRUE, CURRENT_TIMESTAMP),
(18002, 'NORTHERN', '北方城市', 'GEO', FALSE, '["北方","东北","华北","西北","北国"]', TRUE, CURRENT_TIMESTAMP),
(18003, 'SOUTHERN', '南方城市', 'GEO', FALSE, '["南方","江南","华南","西南","华东"]', TRUE, CURRENT_TIMESTAMP),
(18004, 'RECENT_SNOW', '近期有雪', 'WEATHER_DYNAMIC', TRUE, '["下雪","看雪","玩雪","冰雪","滑雪","雾凇","雪景","最近下雪"]', TRUE, CURRENT_TIMESTAMP),
(18005, 'WARM_ESCAPE', '近期暖和', 'WEATHER_DYNAMIC', TRUE, '["暖和","避寒","温暖","不冷","过冬","阳光","暖冬","最近暖和"]', TRUE, CURRENT_TIMESTAMP),
(18006, 'PANDA', '大熊猫', 'LANDMARK', FALSE, '["熊猫","大熊猫","国宝","花花"]', TRUE, CURRENT_TIMESTAMP),
(18007, 'HISTORIC_CULTURE', '文化底蕴丰富', 'CULTURE', FALSE, '["文化","历史","古建","古都","博物馆","古城","人文","历史底蕴","文物"]', TRUE, CURRENT_TIMESTAMP),
(18008, 'JIANGNAN', '江南水乡', 'CULTURE', FALSE, '["江南","水乡","古镇","园林","小桥流水","烟雨"]', TRUE, CURRENT_TIMESTAMP),
(18009, 'FOOD_PARADISE', '美食烟火', 'FOOD', FALSE, '["美食","小吃","火锅","吃货","夜市","碳水","海鲜","烧烤"]', TRUE, CURRENT_TIMESTAMP),
(18010, 'NATURE_SCENERY', '山水自然', 'GEO', FALSE, '["山水","自然","徒步","草原","雪山","湖泊","森林","高原","秘境"]', TRUE, CURRENT_TIMESTAMP),
(18011, 'FAMILY_EASY', '亲子轻松', 'AUDIENCE', FALSE, '["亲子","带娃","老人","父母","轻松","不累","休闲","慢游"]', TRUE, CURRENT_TIMESTAMP),
(18012, 'NIGHT_VIBE', '都市夜景', 'CULTURE', FALSE, '["夜景","赛博","霓虹","都市","摩登","打卡","拍照"]', TRUE, CURRENT_TIMESTAMP),
(18013, 'BUDGET_FRIENDLY', '高性价比', 'PACE', FALSE, '["省钱","便宜","穷游","学生党","性价比","预算低"]', TRUE, CURRENT_TIMESTAMP),
(18014, 'WINTER_SNOW_LANDMARK', '冰雪名城', 'CLIMATE', FALSE, '["冰雪大世界","雪乡","亚布力","长白山","极光","冰雕"]', TRUE, CURRENT_TIMESTAMP);

-- Seed 2026 & 2027 Chinese public holidays
INSERT INTO kb_holiday_calendar (id, holiday_year, holiday_code, holiday_name, start_date, end_date, total_days) VALUES
(19001, 2026, 'NEW_YEAR', '元旦', '2026-01-01', '2026-01-03', 3),
(19002, 2026, 'SPRING_FESTIVAL', '春节', '2026-02-15', '2026-02-23', 9),
(19003, 2026, 'QINGMING', '清明节', '2026-04-04', '2026-04-06', 3),
(19004, 2026, 'LABOR_DAY', '五一劳动节', '2026-05-01', '2026-05-05', 5),
(19005, 2026, 'DRAGON_BOAT', '端午节', '2026-06-19', '2026-06-21', 3),
(19006, 2026, 'MID_AUTUMN', '中秋节', '2026-09-25', '2026-09-27', 3),
(19007, 2026, 'NATIONAL_DAY', '国庆节', '2026-10-01', '2026-10-07', 7),
(19008, 2027, 'NEW_YEAR', '元旦', '2027-01-01', '2027-01-03', 3),
(19009, 2027, 'SPRING_FESTIVAL', '春节', '2027-02-05', '2027-02-13', 9),
(19010, 2027, 'QINGMING', '清明节', '2027-04-03', '2027-04-05', 3),
(19011, 2027, 'LABOR_DAY', '五一劳动节', '2027-05-01', '2027-05-05', 5),
(19012, 2027, 'DRAGON_BOAT', '端午节', '2027-06-09', '2027-06-11', 3),
(19013, 2027, 'MID_AUTUMN', '中秋节', '2027-09-15', '2027-09-17', 3),
(19014, 2027, 'NATIONAL_DAY', '国庆节', '2027-10-01', '2027-10-07', 7);

-- Seed initial city-tag relations grounded strictly on kb_city_profile(id)
INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 1, c.id, 18001, 1.80, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('青岛','威海','烟台','大连','厦门','泉州','三亚','珠海','北海','秦皇岛','舟山');

INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 2, c.id, 18002, 1.50, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('北京','西安','哈尔滨','沈阳','大连','长春','延吉','牡丹江','漠河','太原','大同','平遥','青岛','威海','烟台','济南','洛阳','开封','乌鲁木齐','兰州','呼和浩特');

INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 3, c.id, 18003, 1.50, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('南京','苏州','杭州','上海','厦门','泉州','成都','重庆','昆明','大理','丽江','三亚','广州','深圳','桂林','长沙','武汉','扬州','绍兴');

INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 4, c.id, 18014, 1.90, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('哈尔滨','牡丹江','漠河','长春','延吉','乌鲁木齐','沈阳');

INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 5, c.id, 18005, 1.80, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('三亚','厦门','泉州','昆明','大理','广州','深圳','珠海','北海');

INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 6, c.id, 18006, 2.00, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('成都','重庆','雅安','西安');

INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 7, c.id, 18007, 1.80, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('西安','北京','南京','洛阳','大同','平遥','太原','苏州','杭州','泉州','开封','成都','沈阳');

INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 8, c.id, 18008, 1.90, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('南京','苏州','杭州','扬州','绍兴','无锡','嘉兴');

INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 9, c.id, 18009, 1.70, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('成都','重庆','西安','长沙','广州','延吉','泉州','顺德','南京','武汉','沈阳');

INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 10, c.id, 18010, 1.70, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('大理','丽江','桂林','昆明','乌鲁木齐','兰州','拉萨','九寨沟','张家界','黄山','威海');

INSERT INTO kb_city_tag_rel (id, city_id, tag_id, base_weight, dynamic_score, source, updated_at)
SELECT 20000 + c.id * 100 + 11, c.id, 18011, 1.50, 0.00, 'SEED', CURRENT_TIMESTAMP
FROM kb_city_profile c WHERE c.city_name IN ('青岛','威海','厦门','三亚','苏州','杭州','成都','北京','珠海','大连');
