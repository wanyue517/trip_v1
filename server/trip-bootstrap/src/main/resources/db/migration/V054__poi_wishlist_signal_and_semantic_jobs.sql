-- V054: Top-50 City Amap + LLM Semantic Enrichment Pipeline & Wishlist Popularity Signal Flywheel
-- Adds wishlist_hit_count and semantic_enriched_at to kb_city_guide_entry,
-- and registers scheduled jobs for Top-50 semantic enrichment and Wishlist UGC popularity feedback.

ALTER TABLE kb_city_guide_entry
    ADD COLUMN wishlist_hit_count INT NOT NULL DEFAULT 0 COMMENT '用户心愿池/小红书导入累计热度次数',
    ADD COLUMN semantic_enriched_at TIMESTAMP NULL COMMENT '最近一次AI语义补全时间';

-- Backfill wishlist_hit_count from existing user_wishlist_item records
UPDATE kb_city_guide_entry g
SET g.wishlist_hit_count = (
    SELECT COUNT(*)
    FROM user_wishlist_item w
    WHERE w.matched_kb_poi_id = g.id
)
WHERE EXISTS (
    SELECT 1 FROM user_wishlist_item w WHERE w.matched_kb_poi_id = g.id
);

-- Register Top-50 Hot City Semantic Enrichment Job (daily at 03:30)
INSERT INTO sys_scheduled_job (
    id, job_code, job_name, job_group, description, cron_expr, interval_label,
    enabled, notify_email_enabled, last_status, created_at, updated_at
)
SELECT
    540001,
    'JOB_TOP_CITY_SEMANTIC_ENRICH',
    '热门50城高德扫描与AI语义补全',
    'POI_DISCOVERY',
    '聚焦热度Top50城市：高德多业态召回 + AI离线语义补全（昼夜适宜度/时长/闭馆/预约）+ 4道护栏校验，输出至Diff审核台',
    '0 30 3 * * ?',
    '每日 03:30',
    1,
    0,
    'IDLE',
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
WHERE NOT EXISTS (
    SELECT 1 FROM sys_scheduled_job WHERE job_code = 'JOB_TOP_CITY_SEMANTIC_ENRICH'
);

-- Register Wishlist UGC Popularity Feedback & Auto-Proposal Job (daily at 04:10)
INSERT INTO sys_scheduled_job (
    id, job_code, job_name, job_group, description, cron_expr, interval_label,
    enabled, notify_email_enabled, last_status, created_at, updated_at
)
SELECT
    540002,
    'JOB_WISHLIST_POPULARITY_SYNC',
    '心愿池高频景点热度反哺与入库提案',
    'POI_DISCOVERY',
    '汇总用户从攻略/小红书导入的心愿地点：同步命中次数至景点权重，并将未入库高频地点提报至Diff审核台',
    '0 10 4 * * ?',
    '每日 04:10',
    1,
    0,
    'IDLE',
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
WHERE NOT EXISTS (
    SELECT 1 FROM sys_scheduled_job WHERE job_code = 'JOB_WISHLIST_POPULARITY_SYNC'
);
