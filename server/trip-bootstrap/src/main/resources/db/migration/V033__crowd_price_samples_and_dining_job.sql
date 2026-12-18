CREATE TABLE IF NOT EXISTS kb_crowd_price_sample (
    id BIGINT PRIMARY KEY,
    sample_type VARCHAR(24) NOT NULL,
    city_id BIGINT NULL,
    city_name VARCHAR(64) NULL,
    from_city VARCHAR(64) NULL,
    to_city VARCHAR(64) NULL,
    travel_month INT NULL,
    is_weekend_or_holiday TINYINT(1) NOT NULL DEFAULT 0,
    unit_price_cny DECIMAL(10,2) NOT NULL,
    service_hint VARCHAR(64) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_crowd_price_city_type ON kb_crowd_price_sample (city_id, sample_type);
CREATE INDEX idx_crowd_price_corridor ON kb_crowd_price_sample (from_city, to_city, sample_type);

INSERT INTO sys_scheduled_job (
    id, job_code, job_name, job_group, description, cron_expr, interval_label,
    enabled, notify_email_enabled, notify_email_to, last_status, created_at, updated_at
)
SELECT
    900007,
    'JOB_AMAP_DINING_COST_SAMPLING',
    '全国391城高德餐饮人均消费自动抽样',
    'FARE',
    '按城市轮询抽样高德热门餐厅人均消费（P25/P75 抗极值分位数），自动校准城市每日餐饮预算基线',
    '0 30 4 1,15 * *',
    '每半月 04:30（轮询20城）',
    1,
    0,
    'admin@qinglv.local',
    'IDLE',
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
WHERE NOT EXISTS (
    SELECT 1 FROM sys_scheduled_job WHERE job_code = 'JOB_AMAP_DINING_COST_SAMPLING'
);
