-- ============================================================================
-- 轻旅 Trip V1 · 全国 391 城全量独立数据一键导入主入口 (MySQL 8 / SOURCE 模式)
-- 用法：在 server/scripts/data-import 目录下执行：
--   mysql -u root -p --default-character-set=utf8mb4 qinglv_trip < import_all.sql
-- 说明：所有脚本均幂等可重复执行，完全独立于 Flyway 架构升级迁移脚本
-- ============================================================================

SET NAMES utf8mb4;

SOURCE 00_master_all_china_cities.sql;
SOURCE 01_batch_north_china.sql;
SOURCE 02_batch_northeast.sql;
SOURCE 03_batch_east_china_1.sql;
SOURCE 04_batch_east_china_2.sql;
SOURCE 05_batch_central_china.sql;
SOURCE 06_batch_south_china.sql;
SOURCE 07_batch_southwest.sql;
SOURCE 08_batch_northwest.sql;
SOURCE 09_intercity_corridors.sql;
SOURCE 10_scenic_anchors_and_classic_routes.sql;
SOURCE 11_booking_rules_and_scheduled_jobs.sql;
SOURCE 12_supplement_36_cities_from_level3.sql;
SOURCE 13_supplement_osm_t1_pois.sql;
