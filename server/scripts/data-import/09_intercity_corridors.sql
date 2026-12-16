-- ============================================================================
-- 轻旅 Trip V1 · 独立数据导入脚本 [Batch 09]: 全国真实已开通跨城地铁与城际轨交白名单
-- 说明：
--   1. 严格白名单绑定，MultiModalGraphBuilder 仅在命中本表时才推荐跨城地铁/城际轨交；
--   2. 幂等可重复执行，完全独立于 Flyway 升级脚本（ID 段 690001..690999）。
-- ============================================================================

-- 1. 跨城地铁（直通两城，免安检候车）
INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690001, c1.id, c2.id, '广州', '佛山', 'CROSS_CITY_METRO', '广佛线 / 广州7号线西延段', '广州西塱/沥滘站', '佛山祖庙/北滘公园站', 40, 6.00, 8.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '广州' AND c2.city_name = '佛山'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '广州' AND x.to_city_name = '佛山' AND x.line_name = '广佛线 / 广州7号线西延段');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690002, c1.id, c2.id, '上海', '苏州', 'CROSS_CITY_METRO', '上海11号线换乘苏州11号线', '上海11号线(花桥站换乘)', '苏州11号线(唯亭/园区)', 75, 10.00, 14.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '上海' AND c2.city_name = '苏州'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '上海' AND x.to_city_name = '苏州' AND x.line_name = '上海11号线换乘苏州11号线');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690003, c1.id, c2.id, '西安', '咸阳', 'CROSS_CITY_METRO', '西安地铁1号线三期', '西安北大街/纺织城', '咸阳西站/中华西路', 45, 6.00, 8.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '西安' AND c2.city_name = '咸阳'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '西安' AND x.to_city_name = '咸阳' AND x.line_name = '西安地铁1号线三期');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690004, c1.id, c2.id, '杭州', '绍兴', 'CROSS_CITY_METRO', '杭州5号线换乘绍兴1号线', '杭州姑娘桥站', '绍兴城市广场/鲁迅故里', 60, 8.00, 12.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '杭州' AND c2.city_name = '绍兴'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '杭州' AND x.to_city_name = '绍兴' AND x.line_name = '杭州5号线换乘绍兴1号线');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690005, c1.id, c2.id, '杭州', '嘉兴', 'CROSS_CITY_METRO', '杭州9号线换乘杭海城际', '杭州临平南高铁站', '海宁皮革城/浙大国际校区', 60, 10.00, 14.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '杭州' AND c2.city_name = '嘉兴'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '杭州' AND x.to_city_name = '嘉兴' AND x.line_name = '杭州9号线换乘杭海城际');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690006, c1.id, c2.id, '南京', '镇江', 'CROSS_CITY_METRO', '南京地铁S6宁句线', '南京马群站', '句容站', 50, 8.00, 10.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '南京' AND c2.city_name = '镇江'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '南京' AND x.to_city_name = '镇江' AND x.line_name = '南京地铁S6宁句线');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690007, c1.id, c2.id, '南京', '滁州', 'CROSS_CITY_METRO', '滁宁城际铁路S4线', '汊河/南京北方向', '滁州高铁站/琅琊山', 40, 8.00, 12.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '南京' AND c2.city_name = '滁州'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '南京' AND x.to_city_name = '滁州' AND x.line_name = '滁宁城际铁路S4线');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690008, c1.id, c2.id, '武汉', '鄂州', 'CROSS_CITY_METRO', '武汉地铁11号线葛店段', '武汉光谷火车站', '鄂州葛店南站', 35, 6.00, 8.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '武汉' AND c2.city_name = '鄂州'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '武汉' AND x.to_city_name = '鄂州' AND x.line_name = '武汉地铁11号线葛店段');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690009, c1.id, c2.id, '深圳', '香港', 'CROSS_CITY_METRO', '福田/罗湖口岸换乘港铁东铁线', '深圳福田/罗湖口岸', '香港尖东/金钟', 50, 38.00, 52.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '深圳' AND c2.city_name = '香港'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '深圳' AND x.to_city_name = '香港' AND x.line_name = '福田/罗湖口岸换乘港铁东铁线');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690010, c1.id, c2.id, '珠海', '澳门', 'CROSS_CITY_METRO', '拱北/青茂/横琴口岸通关接驳', '珠海拱北/横琴口岸', '澳门关闸/路氹轻轨', 30, 6.00, 15.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '珠海' AND c2.city_name = '澳门'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '珠海' AND x.to_city_name = '澳门' AND x.line_name = '拱北/青茂/横琴口岸通关接驳');

-- 2. 都市圈高频城际铁路（公交化运营，随到随走）
INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690011, c1.id, c2.id, '北京', '天津', 'INTERCITY_RAIL', '京津城际', '北京南站', '天津站', 32, 54.00, 58.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '北京' AND c2.city_name = '天津'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '北京' AND x.to_city_name = '天津' AND x.line_name = '京津城际');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690012, c1.id, c2.id, '郑州', '开封', 'INTERCITY_RAIL', '郑开城际', '郑州东站', '宋城路站', 28, 18.00, 22.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '郑州' AND c2.city_name = '开封'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '郑州' AND x.to_city_name = '开封' AND x.line_name = '郑开城际');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690013, c1.id, c2.id, '长沙', '株洲', 'INTERCITY_RAIL', '长株潭城际铁路', '长沙站', '株洲站', 40, 18.00, 25.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '长沙' AND c2.city_name = '株洲'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '长沙' AND x.to_city_name = '株洲' AND x.line_name = '长株潭城际铁路');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690014, c1.id, c2.id, '长沙', '湘潭', 'INTERCITY_RAIL', '长株潭城际铁路', '长沙站', '湘潭站', 38, 18.00, 25.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '长沙' AND c2.city_name = '湘潭'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '长沙' AND x.to_city_name = '湘潭' AND x.line_name = '长株潭城际铁路');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690015, c1.id, c2.id, '广州', '东莞', 'INTERCITY_RAIL', '广惠/穗深城际(广东城际)', '番禺站/广州东站', '西平西站/东莞站', 42, 24.00, 36.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '广州' AND c2.city_name = '东莞'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '广州' AND x.to_city_name = '东莞' AND x.line_name = '广惠/穗深城际(广东城际)');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690016, c1.id, c2.id, '广州', '惠州', 'INTERCITY_RAIL', '广惠城际(广东城际)', '番禺站', '西湖东站', 75, 45.00, 58.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '广州' AND c2.city_name = '惠州'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '广州' AND x.to_city_name = '惠州' AND x.line_name = '广惠城际(广东城际)');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690017, c1.id, c2.id, '广州', '珠海', 'INTERCITY_RAIL', '广珠城际', '广州南站', '珠海站', 58, 55.00, 70.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '广州' AND c2.city_name = '珠海'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '广州' AND x.to_city_name = '珠海' AND x.line_name = '广珠城际');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690018, c1.id, c2.id, '广州', '中山', 'INTERCITY_RAIL', '广珠城际', '广州南站', '中山站', 35, 35.00, 45.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '广州' AND c2.city_name = '中山'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '广州' AND x.to_city_name = '中山' AND x.line_name = '广珠城际');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690019, c1.id, c2.id, '广州', '清远', 'INTERCITY_RAIL', '广清城际', '花都站', '清城站', 35, 28.00, 34.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '广州' AND c2.city_name = '清远'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '广州' AND x.to_city_name = '清远' AND x.line_name = '广清城际');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690020, c1.id, c2.id, '广州', '肇庆', 'INTERCITY_RAIL', '广肇城际(广东城际)', '番禺站', '肇庆站', 65, 38.00, 48.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '广州' AND c2.city_name = '肇庆'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '广州' AND x.to_city_name = '肇庆' AND x.line_name = '广肇城际(广东城际)');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690021, c1.id, c2.id, '武汉', '咸宁', 'INTERCITY_RAIL', '武咸城际', '武昌站', '咸宁南站', 45, 25.00, 30.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '武汉' AND c2.city_name = '咸宁'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '武汉' AND x.to_city_name = '咸宁' AND x.line_name = '武咸城际');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690022, c1.id, c2.id, '成都', '德阳', 'INTERCITY_RAIL', '成德城际动车', '成都东站', '广汉北/德阳站', 22, 18.00, 26.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '成都' AND c2.city_name = '德阳'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '成都' AND x.to_city_name = '德阳' AND x.line_name = '成德城际动车');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690023, c1.id, c2.id, '成都', '眉山', 'INTERCITY_RAIL', '成眉城际动车', '成都东站', '眉山东站', 28, 25.00, 32.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '成都' AND c2.city_name = '眉山'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '成都' AND x.to_city_name = '眉山' AND x.line_name = '成眉城际动车');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690024, c1.id, c2.id, '厦门', '泉州', 'INTERCITY_RAIL', '福厦城际动车', '厦门北站', '泉州站', 25, 26.00, 34.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '厦门' AND c2.city_name = '泉州'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '厦门' AND x.to_city_name = '泉州' AND x.line_name = '福厦城际动车');

INSERT INTO kb_intercity_corridor (id, from_city_id, to_city_id, from_city_name, to_city_name, corridor_type, line_name, from_station, to_station, duration_minutes, fare_min, fare_max, bidirectional, enabled, updated_at)
SELECT 690025, c1.id, c2.id, '南京', '马鞍山', 'INTERCITY_RAIL', '宁安城际', '南京南站', '马鞍山东站', 18, 16.00, 22.00, TRUE, TRUE, CURRENT_TIMESTAMP
FROM kb_city_profile c1, kb_city_profile c2 WHERE c1.city_name = '南京' AND c2.city_name = '马鞍山'
AND NOT EXISTS (SELECT 1 FROM kb_intercity_corridor x WHERE x.from_city_name = '南京' AND x.to_city_name = '马鞍山' AND x.line_name = '宁安城际');
