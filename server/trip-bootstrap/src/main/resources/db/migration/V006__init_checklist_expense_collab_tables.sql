CREATE TABLE trip_checklist_item (
    id BIGINT NOT NULL PRIMARY KEY,
    trip_id BIGINT NOT NULL,
    category VARCHAR(24) NOT NULL DEFAULT 'OTHER',
    title VARCHAR(120) NOT NULL,
    checked BOOLEAN NOT NULL DEFAULT FALSE,
    sort_order INT NOT NULL DEFAULT 100,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_checklist_trip ON trip_checklist_item(trip_id, sort_order);

CREATE TABLE trip_expense (
    id BIGINT NOT NULL PRIMARY KEY,
    trip_id BIGINT NOT NULL,
    owner_id BIGINT NOT NULL,
    category VARCHAR(24) NOT NULL DEFAULT 'OTHER',
    title VARCHAR(120) NOT NULL,
    amount DECIMAL(10, 2) NOT NULL,
    currency VARCHAR(8) NOT NULL DEFAULT 'CNY',
    spent_at TIMESTAMP NOT NULL,
    note VARCHAR(255),
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_expense_trip ON trip_expense(trip_id, spent_at);

CREATE TABLE trip_share_member (
    id BIGINT NOT NULL PRIMARY KEY,
    trip_id BIGINT NOT NULL,
    owner_id BIGINT NOT NULL,
    member_user_id BIGINT NULL,
    member_name VARCHAR(64),
    role VARCHAR(16) NOT NULL DEFAULT 'VIEWER',
    invite_token VARCHAR(64) NOT NULL UNIQUE,
    joined_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_share_trip ON trip_share_member(trip_id);
CREATE INDEX idx_share_member ON trip_share_member(member_user_id);
