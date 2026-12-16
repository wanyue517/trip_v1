-- V028: System Dictionary Table (sys_dict_item)
-- Maps all backend uppercase enum/status codes to human-readable Chinese labels and UI badge variants.

CREATE TABLE IF NOT EXISTS sys_dict_item (
    id BIGINT PRIMARY KEY,
    dict_type VARCHAR(64) NOT NULL,
    item_code VARCHAR(64) NOT NULL,
    item_label VARCHAR(120) NOT NULL,
    badge_variant VARCHAR(32) NULL,
    sort_order INT NOT NULL DEFAULT 10,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX uk_sys_dict_type_code ON sys_dict_item (dict_type, item_code);

INSERT INTO sys_dict_item (id, dict_type, item_code, item_label, badge_variant, sort_order) VALUES
-- Proposal Priority
(280001, 'PROPOSAL_PRIORITY', 'P0_URGENT', '紧急预警', 'destructive', 1),
(280002, 'PROPOSAL_PRIORITY', 'P1_HIGH', '高优先级', 'default', 2),
(280003, 'PROPOSAL_PRIORITY', 'P2_NORMAL', '常规更新', 'secondary', 3),
-- Proposal / Feedback Status
(280011, 'REVIEW_STATUS', 'PENDING', '待审核', 'secondary', 1),
(280012, 'REVIEW_STATUS', 'APPROVED', '已通过', 'default', 2),
(280013, 'REVIEW_STATUS', 'REJECTED', '已驳回', 'destructive', 3),
(280014, 'REVIEW_STATUS', 'RESOLVED', '已处理', 'default', 4),
(280015, 'REVIEW_STATUS', 'IGNORED', '已忽略', 'outline', 5),
-- Module / Entity Type
(280021, 'MODULE_TYPE', 'POI', '景点信息', 'outline', 1),
(280022, 'MODULE_TYPE', 'ADVISORY', '闭园与预警', 'destructive', 2),
(280023, 'MODULE_TYPE', 'BOOKING_RULE', '预约规则', 'secondary', 3),
(280024, 'MODULE_TYPE', 'CLASSIC_ROUTE', '经典环线', 'outline', 4),
-- Change Lifecycle Type
(280031, 'CHANGE_TYPE', 'CREATED', '首次新增', 'default', 1),
(280032, 'CHANGE_TYPE', 'VIRAL_SURGE', '爆火上榜', 'default', 2),
(280033, 'CHANGE_TYPE', 'CLOSED', '临时闭园', 'destructive', 3),
(280034, 'CHANGE_TYPE', 'REOPENED', '恢复开放', 'default', 4),
(280035, 'CHANGE_TYPE', 'BOOKING_RULE', '预约规则变动', 'secondary', 5),
(280036, 'CHANGE_TYPE', 'PRICE_CHANGE', '票价变动', 'secondary', 6),
(280037, 'CHANGE_TYPE', 'UPDATED', '信息更新', 'outline', 7),
(280038, 'CHANGE_TYPE', 'ROLLBACK', '历史回滚', 'secondary', 8),
-- Scheduled Job Group
(280041, 'JOB_GROUP', 'POI_DISCOVERY', '景点巡检', 'outline', 1),
(280042, 'JOB_GROUP', 'BOOKING', '预约规则', 'outline', 2),
(280043, 'JOB_GROUP', 'WEATHER', '天气同步', 'outline', 3),
(280044, 'JOB_GROUP', 'FARE', '票价缓存', 'outline', 4),
(280045, 'JOB_GROUP', 'ADVISORY', '汇总通知', 'outline', 5),
-- Job Run Status & Trigger
(280051, 'JOB_STATUS', 'IDLE', '待运行', 'secondary', 1),
(280052, 'JOB_STATUS', 'RUNNING', '运行中', 'default', 2),
(280053, 'JOB_STATUS', 'SUCCESS', '执行成功', 'secondary', 3),
(280054, 'JOB_STATUS', 'FAILED', '执行失败', 'destructive', 4),
(280055, 'TRIGGER_TYPE', 'SCHEDULED', '定时触发', 'outline', 1),
(280056, 'TRIGGER_TYPE', 'MANUAL', '手动触发', 'secondary', 2),
-- Transport Modes
(280061, 'TRANSPORT_MODE', 'DRIVE', '自驾', 'default', 1),
(280062, 'TRANSPORT_MODE', 'HSR', '高铁动车', 'default', 2),
(280063, 'TRANSPORT_MODE', 'INTERCITY', '城际轨交', 'secondary', 3),
(280064, 'TRANSPORT_MODE', 'TRAIN', '普速火车', 'secondary', 4),
(280065, 'TRANSPORT_MODE', 'FLIGHT', '飞机', 'default', 5),
(280066, 'TRANSPORT_MODE', 'CHARTER', '包车拼车', 'secondary', 6),
(280067, 'TRANSPORT_MODE', 'BUS', '城际大巴', 'outline', 7),
(280068, 'TRANSPORT_MODE', 'FERRY', '轮渡游船', 'outline', 8),
-- Route Node Level & Booking Difficulty
(280071, 'NODE_TYPE', 'CITY', '枢纽城市', 'secondary', 1),
(280072, 'NODE_TYPE', 'SCENIC_ANCHOR', '景区锚点', 'default', 2),
(280073, 'BOOKING_DIFFICULTY', 'EASY', '随买随进', 'outline', 1),
(280074, 'BOOKING_DIFFICULTY', 'MODERATE', '建议预约', 'secondary', 2),
(280075, 'BOOKING_DIFFICULTY', 'HARD', '热门难约', 'default', 3),
(280076, 'BOOKING_DIFFICULTY', 'EXTREME', '极难抢票', 'destructive', 4);
