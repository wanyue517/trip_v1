ALTER TABLE kb_city_guide_entry ADD COLUMN scenic_level VARCHAR(24) NOT NULL DEFAULT 'NONE';
ALTER TABLE kb_city_guide_entry ADD COLUMN altitude_m INT NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN address VARCHAR(255) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN contact_phone VARCHAR(64) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN ticket_price_min INT NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN ticket_price_max INT NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN free_policy VARCHAR(255) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN open_time_range VARCHAR(64) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN last_entry_time VARCHAR(32) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN amap_poi_id VARCHAR(64) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN external_rating DECIMAL(3,1) NULL;
ALTER TABLE kb_city_guide_entry ADD COLUMN last_verified_at TIMESTAMP NULL;

CREATE INDEX idx_poi_amap_id ON kb_city_guide_entry (amap_poi_id);
CREATE INDEX idx_poi_last_verified ON kb_city_guide_entry (last_verified_at);
CREATE INDEX idx_poi_scenic_level ON kb_city_guide_entry (scenic_level);

-- Backfill structured free ticket price for already-labeled free POIs
UPDATE kb_city_guide_entry
SET ticket_price_min = 0, ticket_price_max = 0
WHERE ticket_price_min IS NULL
  AND (ticket_info LIKE '%免费%' OR ticket_info LIKE '%免票%' OR ticket_info = '0元');

-- Backfill 5A scenic_level where summary/title explicitly states 5A
UPDATE kb_city_guide_entry
SET scenic_level = '5A'
WHERE scenic_level = 'NONE'
  AND (summary LIKE '%5A%' OR title LIKE '%5A%');

-- Register automated Amap City-by-City Missing/New POI Discovery Job
INSERT INTO sys_scheduled_job (
    id, job_code, job_name, job_group, description, cron_expr, interval_label,
    enabled, notify_email_enabled, notify_email_to, last_status, created_at, updated_at
)
SELECT
    900006,
    'JOB_AMAP_CITY_POI_DISCOVERY',
    '全国391城高德新增与缺失景点轮询',
    'POI_DISCOVERY',
    '每天轮询15座城市的高德高分景区与博物馆榜，自动发现未收录及新晋网红景点并生成待审核提案',
    '0 15 3 * * *',
    '每天 03:15（轮询15城，约26天全覆盖）',
    1,
    1,
    'admin@qinglv.local',
    'IDLE',
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
WHERE NOT EXISTS (
    SELECT 1 FROM sys_scheduled_job WHERE job_code = 'JOB_AMAP_CITY_POI_DISCOVERY'
);
