CREATE TABLE IF NOT EXISTS sys_storage_config (
    id BIGINT PRIMARY KEY,
    config_name VARCHAR(80) NOT NULL,
    provider_type VARCHAR(24) NOT NULL,
    endpoint VARCHAR(255) NULL,
    region VARCHAR(64) NULL,
    bucket VARCHAR(128) NULL,
    access_key VARCHAR(128) NULL,
    secret_key VARCHAR(255) NULL,
    public_base_url VARCHAR(255) NULL,
    path_prefix VARCHAR(128) NULL DEFAULT 'uploads',
    local_root_dir VARCHAR(255) NULL DEFAULT './data/media',
    direct_upload_enabled TINYINT(1) NOT NULL DEFAULT 1,
    max_image_mb INT NOT NULL DEFAULT 10,
    max_video_mb INT NOT NULL DEFAULT 40,
    max_video_sec INT NOT NULL DEFAULT 60,
    is_active TINYINT(1) NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS sys_media_asset (
    id BIGINT PRIMARY KEY,
    storage_config_id BIGINT NULL,
    provider_type VARCHAR(24) NOT NULL,
    biz_scope VARCHAR(32) NOT NULL DEFAULT 'SOCIAL',
    owner_id BIGINT NOT NULL,
    object_key VARCHAR(255) NOT NULL,
    public_url VARCHAR(500) NOT NULL,
    media_type VARCHAR(16) NOT NULL,
    mime_type VARCHAR(80) NOT NULL,
    size_bytes BIGINT NOT NULL DEFAULT 0,
    width INT NULL,
    height INT NULL,
    duration_sec INT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_media_asset_owner ON sys_media_asset (owner_id, created_at);
CREATE INDEX idx_media_asset_cfg ON sys_media_asset (storage_config_id);

INSERT INTO sys_storage_config (
    id, config_name, provider_type, public_base_url, path_prefix, local_root_dir,
    direct_upload_enabled, max_image_mb, max_video_mb, max_video_sec, is_active, created_at, updated_at
)
SELECT
    910001, '默认服务器本地存储', 'LOCAL_DISK', '', 'uploads', './data/media',
    1, 10, 40, 60, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (
    SELECT 1 FROM sys_storage_config WHERE id = 910001
);
