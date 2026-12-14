-- V014: City visual assets (illustration/stamp/theme color), DB-driven Trip Theme tables, and route topology on trip
-- Strictly MySQL 8 & H2 compatible

ALTER TABLE kb_city_profile ADD COLUMN illustration_url VARCHAR(512);
ALTER TABLE kb_city_profile ADD COLUMN stamp_icon_key VARCHAR(64);
ALTER TABLE kb_city_profile ADD COLUMN theme_color_hex VARCHAR(16) NOT NULL DEFAULT '#2865DA';

CREATE TABLE kb_trip_theme (
    id BIGINT NOT NULL PRIMARY KEY,
    theme_code VARCHAR(48) NOT NULL UNIQUE,
    theme_name VARCHAR(64) NOT NULL,
    subtitle VARCHAR(128),
    min_match_count INT NOT NULL DEFAULT 2,
    priority INT NOT NULL DEFAULT 100,
    illustration_url VARCHAR(512),
    cover_image_url VARCHAR(512),
    accent_color VARCHAR(16) NOT NULL DEFAULT '#2865DA',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE kb_trip_theme_city (
    id BIGINT NOT NULL PRIMARY KEY,
    theme_id BIGINT NOT NULL,
    city_id BIGINT NOT NULL,
    CONSTRAINT uk_theme_city UNIQUE (theme_id, city_id)
);

CREATE INDEX idx_theme_city_city ON kb_trip_theme_city (city_id);

ALTER TABLE trip ADD COLUMN theme_name VARCHAR(64);
ALTER TABLE trip ADD COLUMN theme_illustration_url VARCHAR(512);
ALTER TABLE trip ADD COLUMN theme_color_hex VARCHAR(16);
ALTER TABLE trip ADD COLUMN route_topology VARCHAR(24) NOT NULL DEFAULT 'OUT_AND_BACK';

-- Seed baseline cultural/regional themes linked to kb_city_profile (all editable in Admin)
INSERT INTO kb_trip_theme (id, theme_code, theme_name, subtitle, min_match_count, priority, accent_color, enabled) VALUES
(950001, 'JIANGNAN', '江南之旅', '水巷园林与金陵西湖', 1, 10, '#087D68', TRUE),
(950002, 'SHANXI_ANCIENT', '三晋古建行', '千年地上古建与晋商古城', 2, 15, '#B9512A', TRUE),
(950003, 'JIAODONG_COAST', '胶东山海线', '蔚蓝海岸与红瓦灯塔', 2, 15, '#2865DA', TRUE),
(950004, 'CHUAN_YU', '巴蜀烟火行', '熊猫美食与8D山城', 2, 15, '#B9512A', TRUE),
(950005, 'YUNNAN_WIND', '彩云之南', '苍山洱海与雪山古城', 2, 15, '#087D68', TRUE),
(950006, 'CHANGAN_LUOYANG', '盛唐双都行', '十三朝长安与神都洛阳', 2, 20, '#95630B', TRUE);

-- Link seeded cities to themes (IDs match V012 kb_city_profile IDs)
INSERT INTO kb_trip_theme_city (id, theme_id, city_id) VALUES
-- 江南之旅: 南京(800802), 杭州(800801), 上海(800701)
(951001, 950001, 800802),
(951002, 950001, 800801),
(951003, 950001, 800701),
-- 三晋古建行: 太原(800201), 平遥(800202), 大同(800203), 运城(800204), 忻州(800205)
(951011, 950002, 800201),
(951012, 950002, 800202),
(951013, 950002, 800203),
(951014, 950002, 800204),
(951015, 950002, 800205),
-- 胶东山海线: 威海(800301), 青岛(800302), 烟台(800303), 济南(800304)
(951021, 950003, 800301),
(951022, 950003, 800302),
(951023, 950003, 800303),
(951024, 950003, 800304),
-- 巴蜀烟火行: 成都(800401), 乐山(800402), 重庆(800501)
(951031, 950004, 800401),
(951032, 950004, 800402),
(951033, 950004, 800501),
-- 彩云之南: 昆明(800808), 大理(800809), 丽江(800810)
(951041, 950005, 800808),
(951042, 950005, 800809),
(951043, 950005, 800810),
-- 盛唐双都行: 西安(800101), 洛阳(800804)
(951051, 950006, 800101),
(951052, 950006, 800804);
