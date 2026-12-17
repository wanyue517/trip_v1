-- ============================================================================
-- 10_scenic_anchors_and_classic_routes.sql
-- Standalone Data Import:
--   Part A: Mark Nationwide Independent Scenic Anchors (is_route_anchor = 1)
--           using the 4-Dimension Rule + explicit verified anchor_name & coords
--   Part B: Seed 20 Flagship DB-Grounded Classic Routes (kb_classic_route)
-- ============================================================================

-- Part A1: Explicit flagship scenic anchors (exact short anchor_name + verified GCJ02/WGS84 coords)
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '华山', latitude = 34.4906, longitude = 110.0894 WHERE title LIKE '%华山%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '拉卜楞寺', latitude = 35.1969, longitude = 102.4992 WHERE title LIKE '%拉卜楞寺%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '郎木寺', latitude = 34.0858, longitude = 102.6336 WHERE title LIKE '%郎木寺%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '扎尕那', latitude = 34.2361, longitude = 103.1731 WHERE title LIKE '%扎尕那%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '若尔盖', latitude = 33.5758, longitude = 102.9636 WHERE title LIKE '%若尔盖%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '九寨沟', latitude = 33.2600, longitude = 103.9186 WHERE title LIKE '%九寨沟%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '黄龙', latitude = 32.7525, longitude = 103.8286 WHERE title LIKE '%黄龙%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '四姑娘山', latitude = 31.1114, longitude = 102.9022 WHERE title LIKE '%四姑娘山%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '稻城亚丁', latitude = 28.4583, longitude = 100.3408 WHERE title LIKE '%稻城亚丁%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '壶口瀑布', latitude = 36.1464, longitude = 110.4439 WHERE title LIKE '%壶口瀑布%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '茶卡盐湖', latitude = 36.7586, longitude = 99.0764 WHERE title LIKE '%茶卡盐湖%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '青海湖', latitude = 36.8833, longitude = 100.2000 WHERE title LIKE '%青海湖%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '喀纳斯', latitude = 48.7167, longitude = 87.0167 WHERE title LIKE '%喀纳斯%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '禾木', latitude = 48.5678, longitude = 87.4442 WHERE title LIKE '%禾木%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '赛里木湖', latitude = 44.6000, longitude = 81.1667 WHERE title LIKE '%赛里木湖%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '那拉提', latitude = 43.2556, longitude = 84.0067 WHERE title LIKE '%那拉提%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '平遥古城', latitude = 37.2008, longitude = 112.1786 WHERE title LIKE '%平遥%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '凤凰古城', latitude = 27.9483, longitude = 109.5992 WHERE title LIKE '%凤凰古城%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '黄山风景区', latitude = 30.1333, longitude = 118.1667 WHERE title LIKE '%黄山风景区%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '庐山', latitude = 29.5667, longitude = 115.9833 WHERE title LIKE '%庐山%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '武夷山', latitude = 27.7278, longitude = 117.9572 WHERE title LIKE '%武夷山%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '莫高窟', latitude = 40.0358, longitude = 94.8092 WHERE title LIKE '%莫高窟%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '七彩丹霞', latitude = 38.9694, longitude = 100.0622 WHERE title LIKE '%七彩丹霞%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '泸沽湖', latitude = 27.7167, longitude = 100.7833 WHERE title LIKE '%泸沽湖%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '长白山', latitude = 42.0067, longitude = 128.0556 WHERE title LIKE '%长白山%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '黄果树瀑布', latitude = 25.9917, longitude = 105.6667 WHERE title LIKE '%黄果树%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '梵净山', latitude = 27.9089, longitude = 108.6989 WHERE title LIKE '%梵净山%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '恩施大峡谷', latitude = 30.4408, longitude = 109.1708 WHERE title LIKE '%恩施大峡谷%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '云冈石窟', latitude = 40.1097, longitude = 113.1333 WHERE title LIKE '%云冈石窟%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '青木川', latitude = 32.8333, longitude = 105.6167 WHERE title LIKE '%青木川%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '千岛湖', latitude = 29.6042, longitude = 119.0419 WHERE title LIKE '%千岛湖%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '乌镇', latitude = 30.7458, longitude = 120.4861 WHERE title LIKE '%乌镇%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '小西天', latitude = 36.6975, longitude = 110.9286 WHERE title LIKE '%小西天%';
UPDATE kb_city_guide_entry SET is_route_anchor = 1, anchor_name = '悬空寺', latitude = 39.6594, longitude = 113.7083 WHERE title LIKE '%悬空寺%';

-- Part A2: Complete 4-Channel Chinese Scenic Anchor Rule
-- Channel 1 (Remote >= 80km, duration >= 120m, score >= 82): covers 小西天, 郎木寺, 若尔盖, 喀纳斯, 莫高窟, etc.
-- Channel 2 (Mid-range 40-80km, duration >= 180m, score >= 85): covers 华山, 黄山风景区, 平遥古城, 宏村, 乌镇, etc.
UPDATE kb_city_guide_entry e
JOIN kb_city_profile c ON c.id = e.city_id
SET e.is_route_anchor = 1,
    e.anchor_name = COALESCE(NULLIF(e.anchor_name, ''), SUBSTRING_INDEX(SUBSTRING_INDEX(e.title, '(', 1), '（', 1))
WHERE e.enabled = 1
  AND e.is_route_anchor = 0
  AND e.category <> 'HOTEL_ZONE'
  AND e.poi_type NOT IN ('MUSEUM', 'NIGHT_MARKET', 'FOOD_LANDMARK', 'SHOPPING', 'ANCHOR')
  AND e.latitude IS NOT NULL AND e.longitude IS NOT NULL
  AND c.latitude IS NOT NULL AND c.longitude IS NOT NULL
  AND (
    (
      e.duration_min >= 120 AND e.base_score >= 82
      AND (6371 * 2 * ASIN(SQRT(
            POWER(SIN(RADIANS(e.latitude - c.latitude) / 2), 2)
            + COS(RADIANS(c.latitude)) * COS(RADIANS(e.latitude))
            * POWER(SIN(RADIANS(e.longitude - c.longitude) / 2), 2)
          ))) >= 80.0
    )
    OR (
      e.duration_min >= 180 AND e.base_score >= 85
      AND (6371 * 2 * ASIN(SQRT(
            POWER(SIN(RADIANS(e.latitude - c.latitude) / 2), 2)
            + COS(RADIANS(c.latitude)) * COS(RADIANS(e.latitude))
            * POWER(SIN(RADIANS(e.longitude - c.longitude) / 2), 2)
          ))) >= 40.0
    )
  );

-- Part B: 20 Flagship DB-Grounded Classic Routes (kb_classic_route)
REPLACE INTO kb_classic_route
(id, route_code, title, origin_city, region_tag, transport_mode, min_days, max_days, round_trip, nodes_json, summary, popularity, enabled)
VALUES
-- Xi'an Self-Drive & Regional Loops
(260001, 'XIAN_GANNAN_LOOP', '甘南秘境环线', '西安', '甘南', 'DRIVE', 5, 7, 1,
 '[{"nodeType":"CITY","name":"天水","parentCity":"天水"},{"nodeType":"CITY","name":"兰州","parentCity":"兰州"},{"nodeType":"SCENIC_ANCHOR","name":"拉卜楞寺","parentCity":"甘南","lat":35.1969,"lng":102.4992},{"nodeType":"SCENIC_ANCHOR","name":"郎木寺","parentCity":"甘南","lat":34.0858,"lng":102.6336},{"nodeType":"SCENIC_ANCHOR","name":"若尔盖","parentCity":"阿坝","lat":33.5758,"lng":102.9636}]',
 '麦积山石窟、拉卜楞寺藏传佛韵、郎木寺与若尔盖草原一线串联的西北王牌自驾环线', 98, 1),

(260002, 'XIAN_QINLING_LOOP', '秦岭山水自驾环线', '西安', '秦岭', 'DRIVE', 3, 4, 1,
 '[{"nodeType":"CITY","name":"商洛","parentCity":"商洛"},{"nodeType":"CITY","name":"安康","parentCity":"安康"},{"nodeType":"CITY","name":"汉中","parentCity":"汉中"},{"nodeType":"CITY","name":"宝鸡","parentCity":"宝鸡"}]',
 '穿越秦岭腹地与汉江谷地，山水避暑与山路驾控体验兼得', 94, 1),

(260003, 'XIAN_SHANNAN_LOOP', '陕南人文慢游环线', '西安', '陕南', 'DRIVE', 3, 5, 1,
 '[{"nodeType":"CITY","name":"汉中","parentCity":"汉中"},{"nodeType":"SCENIC_ANCHOR","name":"青木川","parentCity":"汉中","lat":32.8333,"lng":105.6167},{"nodeType":"CITY","name":"广元","parentCity":"广元"}]',
 '两汉三国遗迹、青木川古镇与蜀道剑门关顺路串联，节奏舒缓', 91, 1),

(260004, 'XIAN_SHANBEI_LOOP', '陕北黄土黄河环线', '西安', '陕北', 'DRIVE', 3, 4, 1,
 '[{"nodeType":"CITY","name":"延安","parentCity":"延安"},{"nodeType":"SCENIC_ANCHOR","name":"壶口瀑布","parentCity":"延安","lat":36.1464,"lng":110.4439},{"nodeType":"CITY","name":"榆林","parentCity":"榆林"}]',
 '黄河壶口瀑布、延安红色地标与靖边波浪谷，高速路况极佳', 90, 1),

(260005, 'XIAN_HUASHAN_LUOYANG', '华山洛阳古都线', '西安', '华山', 'DRIVE', 3, 4, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"华山","parentCity":"渭南","lat":34.4906,"lng":110.0894},{"nodeType":"CITY","name":"三门峡","parentCity":"三门峡"},{"nodeType":"CITY","name":"洛阳","parentCity":"洛阳"}]',
 '西岳华山险峰直连洛阳龙门石窟与盛唐夜景，车程轻松', 93, 1),

-- Chengdu / Western Sichuan Loops
(260006, 'CD_CHUANXI_SMALL_LOOP', '川西雪山小环线', '成都', '川西', 'DRIVE', 4, 5, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"四姑娘山","parentCity":"阿坝","lat":31.1114,"lng":102.9022},{"nodeType":"CITY","name":"甘孜","parentCity":"甘孜"},{"nodeType":"CITY","name":"雅安","parentCity":"雅安"}]',
 '四姑娘山双桥沟、丹巴藏寨、墨石公园与新都桥摄影天堂', 97, 1),

(260007, 'CD_JIUZHAI_RUOERGAI', '九寨沟若尔盖环线', '成都', '川北', 'DRIVE', 5, 6, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"黄龙","parentCity":"阿坝","lat":32.7525,"lng":103.8286},{"nodeType":"SCENIC_ANCHOR","name":"九寨沟","parentCity":"阿坝","lat":33.2600,"lng":103.9186},{"nodeType":"SCENIC_ANCHOR","name":"若尔盖","parentCity":"阿坝","lat":33.5758,"lng":102.9636}]',
 '九寨翠海叠瀑、黄龙钙化池与若尔盖花湖草原一网打尽', 96, 1),

(260008, 'CD_DAOCHENG_BIG_LOOP', '川西稻城亚丁大环线', '成都', '川西', 'DRIVE', 7, 8, 1,
 '[{"nodeType":"CITY","name":"甘孜","parentCity":"甘孜"},{"nodeType":"SCENIC_ANCHOR","name":"稻城亚丁","parentCity":"甘孜","lat":28.4583,"lng":100.3408},{"nodeType":"CITY","name":"雅安","parentCity":"雅安"}]',
 '318国道精华段直抵香格里拉之魂稻城亚丁，雪山海子极致风光', 95, 1),

-- Lanzhou / Xining Loops
(260009, 'XN_QINGGAN_BIG_LOOP', '青甘大环线', '西宁', '青甘', 'DRIVE', 6, 8, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"青海湖","parentCity":"海北","lat":36.8833,"lng":100.2000},{"nodeType":"SCENIC_ANCHOR","name":"茶卡盐湖","parentCity":"海西","lat":36.7586,"lng":99.0764},{"nodeType":"SCENIC_ANCHOR","name":"莫高窟","parentCity":"酒泉","lat":40.0358,"lng":94.8092},{"nodeType":"SCENIC_ANCHOR","name":"七彩丹霞","parentCity":"张掖","lat":38.9694,"lng":100.0622}]',
 '盐湖、戈壁、莫高窟壁画与七彩丹霞组成的西北终极自驾大环线', 99, 1),

(260010, 'LZ_HEXI_CORRIDOR', '河西走廊高铁人文线', '兰州', '河西走廊', 'HSR', 5, 6, 0,
 '[{"nodeType":"CITY","name":"武威","parentCity":"武威"},{"nodeType":"CITY","name":"张掖","parentCity":"张掖"},{"nodeType":"CITY","name":"嘉峪关","parentCity":"嘉峪关"},{"nodeType":"CITY","name":"酒泉","parentCity":"酒泉"}]',
 '全程动车高铁串联武威、张掖丹霞、嘉峪关城楼与敦煌莫高窟', 96, 1),

(260011, 'LZ_GANNAN_SMALL_LOOP', '甘南扎尕那小环线', '兰州', '甘南', 'DRIVE', 4, 5, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"拉卜楞寺","parentCity":"甘南","lat":35.1969,"lng":102.4992},{"nodeType":"SCENIC_ANCHOR","name":"郎木寺","parentCity":"甘南","lat":34.0858,"lng":102.6336},{"nodeType":"SCENIC_ANCHOR","name":"扎尕那","parentCity":"甘南","lat":34.2361,"lng":103.1731}]',
 '短程直入甘南核心腹地，拉卜楞寺、郎木寺与扎尕那石城全覆盖', 95, 1),

-- Xinjiang Loops
(260012, 'URUMQI_KANAS_LOOP', '北疆喀纳斯禾木环线', '乌鲁木齐', '北疆', 'DRIVE', 6, 8, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"喀纳斯","parentCity":"阿勒泰","lat":48.7167,"lng":87.0167},{"nodeType":"SCENIC_ANCHOR","name":"禾木","parentCity":"阿勒泰","lat":48.5678,"lng":87.4442},{"nodeType":"CITY","name":"克拉玛依","parentCity":"克拉玛依"}]',
 '喀纳斯湖、禾木晨雾木屋与世界魔鬼城环游', 97, 1),

(260013, 'URUMQI_YILI_LOOP', '伊犁赛里木湖草原环线', '乌鲁木齐', '伊犁', 'DRIVE', 6, 7, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"赛里木湖","parentCity":"博尔塔拉","lat":44.6000,"lng":81.1667},{"nodeType":"CITY","name":"伊犁","parentCity":"伊犁"},{"nodeType":"SCENIC_ANCHOR","name":"那拉提","parentCity":"伊犁","lat":43.2556,"lng":84.0067}]',
 '大西洋最后一滴眼泪赛里木湖、喀拉峻与那拉提空中草原', 97, 1),

-- Yunnan / Guizhou / Hainan / East China / Inner Mongolia
(260014, 'KM_DIANXIBEI_LOOP', '滇西北风花雪月环线', '昆明', '云南', 'DRIVE', 6, 7, 1,
 '[{"nodeType":"CITY","name":"大理","parentCity":"大理"},{"nodeType":"CITY","name":"丽江","parentCity":"丽江"},{"nodeType":"SCENIC_ANCHOR","name":"泸沽湖","parentCity":"丽江","lat":27.7167,"lng":100.7833},{"nodeType":"CITY","name":"迪庆","parentCity":"迪庆"}]',
 '洱海、丽江古城、泸沽湖与香格里拉雪山草原经典串联', 96, 1),

(260015, 'HK_HAINAN_EAST_LOOP', '海南环岛滨海自驾', '海口', '海南', 'DRIVE', 5, 6, 1,
 '[{"nodeType":"CITY","name":"文昌","parentCity":"文昌"},{"nodeType":"CITY","name":"万宁","parentCity":"万宁"},{"nodeType":"CITY","name":"三亚","parentCity":"三亚"},{"nodeType":"CITY","name":"儋州","parentCity":"儋州"}]',
 '东线冲浪椰林与西线环岛旅游公路落日一站式体验', 95, 1),

(260016, 'HZ_WANNAN_LOOP', '皖南川藏线山水环线', '杭州', '皖南', 'DRIVE', 3, 4, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"千岛湖","parentCity":"杭州","lat":29.6042,"lng":119.0419},{"nodeType":"SCENIC_ANCHOR","name":"黄山风景区","parentCity":"黄山","lat":30.1333,"lng":118.1667},{"nodeType":"CITY","name":"宣城","parentCity":"宣城"}]',
 '徽派古村、黄山奇松与宣城桃岭盘山公路精华自驾', 93, 1),

(260017, 'GY_QIANDONGNAN_LOOP', '黔东南苗寨瀑布环线', '贵阳', '贵州', 'DRIVE', 4, 5, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"黄果树瀑布","parentCity":"安顺","lat":25.9917,"lng":105.6667},{"nodeType":"CITY","name":"黔南","parentCity":"黔南"},{"nodeType":"CITY","name":"黔东南","parentCity":"黔东南"}]',
 '黄果树大瀑布、荔波小七孔与西江千户苗寨精华环游', 94, 1),

(260018, 'SH_JIANGNAN_WATER_LOOP', '江南水乡周末自驾圈', '上海', '江南', 'DRIVE', 2, 3, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"乌镇","parentCity":"嘉兴","lat":30.7458,"lng":120.4861},{"nodeType":"CITY","name":"湖州","parentCity":"湖州"},{"nodeType":"CITY","name":"苏州","parentCity":"苏州"}]',
 '乌镇枕水人家、莫干山竹海与苏州园林周末轻松自驾', 92, 1),

(260019, 'TY_SHANXI_ANCIENT_LOOP', '晋中晋北古建环线', '太原', '山西', 'DRIVE', 4, 5, 1,
 '[{"nodeType":"SCENIC_ANCHOR","name":"平遥古城","parentCity":"晋中","lat":37.2008,"lng":112.1786},{"nodeType":"CITY","name":"忻州","parentCity":"忻州"},{"nodeType":"SCENIC_ANCHOR","name":"云冈石窟","parentCity":"大同","lat":40.1097,"lng":113.1333}]',
 '平遥古城、五台山佛光寺与大同云冈石窟千年古建之旅', 94, 1),

(260020, 'WH_ENSHI_SHENNONGJIA', '鄂西峡谷秘境环线', '武汉', '鄂西', 'DRIVE', 4, 5, 1,
 '[{"nodeType":"CITY","name":"宜昌","parentCity":"宜昌"},{"nodeType":"SCENIC_ANCHOR","name":"恩施大峡谷","parentCity":"恩施","lat":30.4408,"lng":109.1708},{"nodeType":"CITY","name":"神农架","parentCity":"神农架"}]',
 '三峡人家、恩施绝壁大峡谷与神农架原始林海自驾环线', 92, 1);
