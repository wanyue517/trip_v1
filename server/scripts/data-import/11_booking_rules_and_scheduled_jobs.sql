-- ============================================================================
-- 11_booking_rules_and_scheduled_jobs.sql
-- Standalone Data Import:
--   Part A: High-demand scenic spot advance booking lead-time rules
--   Part B: Default Scheduled Jobs for the Dynamic Job Control Center
-- ============================================================================

-- Part A: High-demand scenic spot advance booking rules (EXTREME / HARD / MODERATE)
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 7, booking_difficulty = 'EXTREME',
    booking_channel = '「故宫博物院」微信小程序 · 每晚20:00放7天后门票'
    WHERE title LIKE '%故宫%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 7, booking_difficulty = 'EXTREME',
    booking_channel = '「国家博物馆」官方小程序 · 每天17:00放7天后门票'
    WHERE title LIKE '%国家博物馆%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 5, booking_difficulty = 'EXTREME',
    booking_channel = '「陕西历史博物馆」公众号 · 每天17:00放5天后门票'
    WHERE title LIKE '%陕西历史博物馆%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 5, booking_difficulty = 'EXTREME',
    booking_channel = '「三星堆博物馆」公众号 · 每晚20:00放5天后门票'
    WHERE title LIKE '%三星堆%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 7, booking_difficulty = 'EXTREME',
    booking_channel = '「莫高窟参观预约网」小程序 · 正常A类票建议提前7-15天预约'
    WHERE title LIKE '%莫高窟%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 7, booking_difficulty = 'EXTREME',
    booking_channel = '「布达拉宫票务预订系统」小程序 · 实名预约，旺季提前7天'
    WHERE title LIKE '%布达拉宫%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 3, booking_difficulty = 'HARD',
    booking_channel = '「秦始皇帝陵博物院」公众号 · 建议提前3天预约'
    WHERE title LIKE '%兵马俑%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 3, booking_difficulty = 'HARD',
    booking_channel = '「南京博物院」公众号 · 每天18:00放7天内门票'
    WHERE title LIKE '%南京博物院%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 3, booking_difficulty = 'HARD',
    booking_channel = '「苏州博物馆」官方小程序 · 提前7天每日8:00放票'
    WHERE title LIKE '%苏州博物馆%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 3, booking_difficulty = 'HARD',
    booking_channel = '「阿坝旅游网」小程序 · 旺季限流建议提前3-5天预订'
    WHERE title LIKE '%九寨沟%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 2, booking_difficulty = 'HARD',
    booking_channel = '「华山旅游服务平台」公众号 · 旺季提前2-3天分时预约'
    WHERE title LIKE '%华山%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 2, booking_difficulty = 'MODERATE',
    booking_channel = '「黄山旅游官方平台」小程序 · 提前1-2天分时预约'
    WHERE title LIKE '%黄山风景区%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 2, booking_difficulty = 'MODERATE',
    booking_channel = '「湖南博物院」公众号 · 提前7天20:00放票'
    WHERE title LIKE '%湖南博物院%';
UPDATE kb_city_guide_entry SET reservation_required = 1, booking_lead_days = 2, booking_difficulty = 'MODERATE',
    booking_channel = '「湖北省博物馆」公众号 · 提前5天实名预约'
    WHERE title LIKE '%湖北省博物馆%';

-- Part B: Seed 5 Configurable Scheduled Jobs (controllable in Admin Console without restart)
REPLACE INTO sys_scheduled_job
(id, job_code, job_name, job_group, description, cron_expr, interval_label, enabled, notify_email_enabled, notify_email_to, last_status, last_summary)
VALUES
(270001, 'JOB_POI_TREND_AND_CLOSURE', '每日网红景点与闭园线索巡检', 'POI_DISCOVERY',
 '采集文旅权威源与热点线索，识别爆火新景点与临时闭园/封路事件，增量追加至变更待审队列并发送邮件摘要',
 '0 0 8 * * *', '每天 08:00', 1, 1, 'admin@qinglv.local', 'IDLE', '等待首次执行'),

(270002, 'JOB_BOOKING_RULE_AUDIT', '热门景点预约规则巡检', 'BOOKING',
 '核查高需求5A/博物馆预约提前期、放票时间与限流政策变化，生成P1级变更待审单',
 '0 30 9 * * 1', '每周一 09:30', 1, 1, 'admin@qinglv.local', 'IDLE', '等待首次执行'),

(270003, 'JOB_WEATHER_7D_SYNC', '全国355城7日天气同步', 'WEATHER',
 '定时刷新全国城市实时与未来7日天气预报（客观数据自动直写，无需人工审核）',
 '0 0 */6 * * *', '每 6 小时', 1, 0, NULL, 'IDLE', '等待首次执行'),

(270004, 'JOB_FARE_CACHE_REFRESH', '热门线路票价缓存巡检', 'FARE',
 '清理过期票价缓存并对高频出发地-目的地走廊按需预热参考票价',
 '0 0 4 * * *', '每天 04:00', 1, 0, NULL, 'IDLE', '等待首次执行'),

(270005, 'JOB_DAILY_DIGEST_EMAIL', '待审变更每日邮件汇总', 'ADVISORY',
 '统计今日新增与昨日遗留的P0/P1待审条目，向管理员发送结构化汇总邮件（无待办时不打扰）',
 '0 30 8 * * *', '每天 08:30', 1, 1, 'admin@qinglv.local', 'IDLE', '等待首次执行');
