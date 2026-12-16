-- ============================================================================
-- 轻旅 Trip V1 · 清理旧版知识库城市与景点数据（谨慎执行）
-- 说明：
--   1. 仅清空旧版城市主档、景点、枢纽、预算、天气及关联标签表；
--   2. 严格保留 kb_tag_dict（标签字典，01~08 导入脚本依赖它）、节假日、主题、用户、行程与 AI 配置表；
--   3. 清空后请立即按序执行 00_master_all_china_cities.sql ~ 08_batch_northwest.sql。
-- ============================================================================

DELETE FROM kb_poi_tag_rel;
DELETE FROM kb_city_tag_rel;
DELETE FROM kb_city_guide_entry;
DELETE FROM kb_city_hub;
DELETE FROM kb_city_cost_profile;
DELETE FROM kb_city_weather_daily;
DELETE FROM kb_intercity_corridor;
DELETE FROM kb_city_profile;
