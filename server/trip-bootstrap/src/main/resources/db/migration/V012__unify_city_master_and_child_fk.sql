-- V012: Unify kb_city_profile as the single City Master table and attach city_id to all child tables
-- Strictly MySQL 8 & H2 compatible

ALTER TABLE kb_city_profile ADD COLUMN adcode VARCHAR(16);
ALTER TABLE kb_city_profile ADD COLUMN latitude DECIMAL(10, 6);
ALTER TABLE kb_city_profile ADD COLUMN longitude DECIMAL(10, 6);
ALTER TABLE kb_city_profile ADD COLUMN city_tier VARCHAR(16) NOT NULL DEFAULT 'TIER2';
ALTER TABLE kb_city_profile ADD COLUMN popular_score INT NOT NULL DEFAULT 80;
ALTER TABLE kb_city_profile ADD COLUMN intro VARCHAR(500);
ALTER TABLE kb_city_profile ADD COLUMN cover_image_url VARCHAR(512);

CREATE INDEX idx_city_profile_province ON kb_city_profile (province, enabled, popular_score);
CREATE INDEX idx_city_profile_name ON kb_city_profile (city_name);

-- Link all 5 knowledge-base child tables to kb_city_profile.id via city_id
ALTER TABLE kb_city_hub ADD COLUMN city_id BIGINT;
ALTER TABLE kb_city_guide_entry ADD COLUMN city_id BIGINT;
ALTER TABLE kb_city_cost_profile ADD COLUMN city_id BIGINT;
ALTER TABLE kb_dynamic_advisory ADD COLUMN city_id BIGINT;
ALTER TABLE kb_user_feedback ADD COLUMN city_id BIGINT;

CREATE INDEX idx_hub_city_id ON kb_city_hub (city_id);
CREATE INDEX idx_guide_city_id ON kb_city_guide_entry (city_id);
CREATE INDEX idx_cost_city_id ON kb_city_cost_profile (city_id);
CREATE INDEX idx_advisory_city_id ON kb_dynamic_advisory (city_id);
CREATE INDEX idx_feedback_city_id ON kb_user_feedback (city_id);

-- Seed baseline Chinese cities into kb_city_profile (editable in Admin City Center)
INSERT INTO kb_city_profile (id, city_code, city_name, province, region, adcode, latitude, longitude, city_tier, popular_score, recommended_days_min, recommended_days_max, intro, enabled, updated_at) VALUES
(800101, 'CN-XIY', '西安', '陕西', '西北', '610100', 34.341600, 108.939800, 'NEW_TIER1', 96, 3, 5, '十三朝古都，兵马俑、大雁塔与古城墙汇聚长安烟火', TRUE, CURRENT_TIMESTAMP),
(800102, 'CN-HZG', '汉中', '陕西', '西北', '610700', 33.067500, 107.023300, 'TIER3', 78, 1, 2, '汉文化发祥地，春季油菜花海与兴汉胜境', TRUE, CURRENT_TIMESTAMP),
(800103, 'CN-ENY', '延安', '陕西', '西北', '610600', 36.585400, 109.489800, 'TIER3', 76, 1, 2, '黄土高原红色圣地与壶口瀑布门户', TRUE, CURRENT_TIMESTAMP),

(800201, 'CN-TYN', '太原', '山西', '华北', '140100', 37.870600, 112.548900, 'TIER2', 90, 2, 3, '龙城太原，晋祠北宋彩塑与山西博物院必访', TRUE, CURRENT_TIMESTAMP),
(800202, 'CN-PY', '平遥', '山西', '华北', '140728', 37.189200, 112.175500, 'TOURISM', 93, 1, 2, '世界文化遗产平遥古城、双林寺与晋商票号', TRUE, CURRENT_TIMESTAMP),
(800203, 'CN-DAT', '大同', '山西', '华北', '140200', 40.076800, 113.300100, 'TIER3', 95, 2, 3, '云冈石窟、悬空寺与辽金古建之都', TRUE, CURRENT_TIMESTAMP),
(800204, 'CN-YCU', '运城', '山西', '华北', '140800', 35.026400, 111.007000, 'TIER3', 86, 1, 2, '关公故里、永乐宫壁画与鹳雀楼，西安入晋首站', TRUE, CURRENT_TIMESTAMP),
(800205, 'CN-XZ', '忻州', '山西', '华北', '140900', 38.416700, 112.734200, 'TIER3', 84, 1, 2, '五台山佛教圣地、佛光寺与忻州古城', TRUE, CURRENT_TIMESTAMP),

(800301, 'CN-WEH', '威海', '山东', '华东', '371000', 37.513100, 122.120400, 'TIER3', 92, 3, 5, '千里山海自驾路、火炬八街、猫头山与那香海', TRUE, CURRENT_TIMESTAMP),
(800302, 'CN-TAO', '青岛', '山东', '华东', '370200', 36.067100, 120.382600, 'NEW_TIER1', 95, 2, 4, '红瓦绿树碧海蓝天，八大关、栈桥与崂山', TRUE, CURRENT_TIMESTAMP),
(800303, 'CN-YNT', '烟台', '山东', '华东', '370600', 37.463800, 121.447900, 'TIER2', 85, 2, 3, '蓬莱阁仙境、养马岛果冻海与滨海葡萄酒城', TRUE, CURRENT_TIMESTAMP),
(800304, 'CN-TNA', '济南', '山东', '华东', '370100', 36.651200, 117.120100, 'TIER2', 88, 1, 2, '天下第一泉趵突泉、大明湖与曲水亭街', TRUE, CURRENT_TIMESTAMP),

(800401, 'CN-CTU', '成都', '四川', '西南', '510100', 30.572800, 104.066800, 'NEW_TIER1', 98, 3, 5, '天府之国，大熊猫基地、宽窄巷子与地道川菜', TRUE, CURRENT_TIMESTAMP),
(800402, 'CN-LSN', '乐山', '四川', '西南', '511100', 29.552100, 103.765600, 'TIER3', 89, 1, 2, '乐山大佛、峨眉山与翘脚牛肉甜皮鸭美食之城', TRUE, CURRENT_TIMESTAMP),
(800501, 'CN-CKG', '重庆', '重庆', '西南', '500100', 29.563000, 106.551600, 'NEW_TIER1', 97, 3, 4, '8D魔幻山城，洪崖洞、李子坝轻轨与老火锅', TRUE, CURRENT_TIMESTAMP),

(800601, 'CN-PEK', '北京', '北京', '华北', '110100', 39.904200, 116.407400, 'TIER1', 99, 4, 6, '故宫、长城、颐和园与京味胡同文化', TRUE, CURRENT_TIMESTAMP),
(800701, 'CN-SHA', '上海', '上海', '华东', '310100', 31.230400, 121.473700, 'TIER1', 98, 3, 5, '外滩万国建筑、武康路与迪士尼乐园', TRUE, CURRENT_TIMESTAMP),
(800801, 'CN-HGH', '杭州', '浙江', '华东', '330100', 30.274100, 120.155100, 'NEW_TIER1', 96, 2, 4, '西湖十景、灵隐寺与江南茶山风韵', TRUE, CURRENT_TIMESTAMP),
(800802, 'CN-NKG', '南京', '江苏', '华东', '320100', 32.060300, 118.796900, 'NEW_TIER1', 94, 2, 4, '六朝古都，中山陵、夫子庙与南京博物院', TRUE, CURRENT_TIMESTAMP),
(800803, 'CN-CGO', '郑州', '河南', '华中', '410100', 34.746600, 113.625300, 'NEW_TIER1', 84, 1, 2, '中原枢纽，河南博物院与只有河南戏剧幻城', TRUE, CURRENT_TIMESTAMP),
(800804, 'CN-LYA', '洛阳', '河南', '华中', '410300', 34.619700, 112.454000, 'TIER3', 91, 2, 3, '龙门石窟、白马寺、洛邑古城与牡丹花会', TRUE, CURRENT_TIMESTAMP),
(800805, 'CN-WUH', '武汉', '湖北', '华中', '420100', 30.592800, 114.305500, 'NEW_TIER1', 92, 2, 3, '黄鹤楼、东湖绿道、湖北省博与过早文化', TRUE, CURRENT_TIMESTAMP),
(800806, 'CN-CSX', '长沙', '湖南', '华中', '430100', 28.228200, 112.938800, 'NEW_TIER1', 93, 2, 3, '橘子洲、岳麓山、湖南省博与夜宵之都', TRUE, CURRENT_TIMESTAMP),
(800807, 'CN-CAN', '广州', '广东', '华南', '440100', 23.129100, 113.264400, 'TIER1', 94, 3, 4, '广府早茶、沙面、广州塔与长隆度假区', TRUE, CURRENT_TIMESTAMP),
(800808, 'CN-KMG', '昆明', '云南', '西南', '530100', 24.880100, 102.832900, 'TIER2', 90, 2, 3, '春城昆明，滇池海鸥与入滇首站', TRUE, CURRENT_TIMESTAMP),
(800809, 'CN-DLU', '大理', '云南', '西南', '532901', 25.606500, 100.267600, 'TOURISM', 95, 2, 4, '苍山洱海、喜洲古镇与风花雪月慢生活', TRUE, CURRENT_TIMESTAMP),
(800810, 'CN-LJG', '丽江', '云南', '西南', '530700', 26.872100, 100.229900, 'TOURISM', 94, 2, 4, '丽江古城、玉龙雪山与束河古镇', TRUE, CURRENT_TIMESTAMP),
(800811, 'CN-XMN', '厦门', '福建', '华东', '350200', 24.479800, 118.089400, 'TIER2', 93, 3, 4, '鼓浪屿、环岛路与闽南沙茶美食', TRUE, CURRENT_TIMESTAMP);

-- Backfill city_id on existing child records
UPDATE kb_city_hub h SET city_id = (SELECT c.id FROM kb_city_profile c WHERE c.city_name = h.city_name) WHERE h.city_id IS NULL;
UPDATE kb_city_guide_entry g SET city_id = (SELECT c.id FROM kb_city_profile c WHERE c.city_name = g.city_name) WHERE g.city_id IS NULL;
UPDATE kb_city_cost_profile p SET city_id = (SELECT c.id FROM kb_city_profile c WHERE c.city_name = p.city_name) WHERE p.city_id IS NULL;
UPDATE kb_dynamic_advisory a SET city_id = (SELECT c.id FROM kb_city_profile c WHERE c.city_name = a.city_name) WHERE a.city_id IS NULL;
UPDATE kb_user_feedback f SET city_id = (SELECT c.id FROM kb_city_profile c WHERE c.city_name = f.city_name) WHERE f.city_id IS NULL;
