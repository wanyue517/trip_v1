CREATE TABLE sys_user (
    id BIGINT NOT NULL PRIMARY KEY,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    display_name VARCHAR(64) NOT NULL,
    status VARCHAR(24) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_sys_user_username UNIQUE (username)
);

CREATE TABLE user_preference (
    user_id BIGINT NOT NULL PRIMARY KEY,
    home_city VARCHAR(64),
    budget_pref VARCHAR(32),
    transport_pref VARCHAR(32),
    pace_pref VARCHAR(32),
    interests_json TEXT,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT fk_pref_user FOREIGN KEY (user_id) REFERENCES sys_user(id)
);

CREATE TABLE auth_invite (
    id BIGINT NOT NULL PRIMARY KEY,
    code_hash VARCHAR(128) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    max_uses INT NOT NULL,
    used_count INT NOT NULL DEFAULT 0,
    revoked_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_auth_invite_code UNIQUE (code_hash)
);

CREATE TABLE auth_session (
    id BIGINT NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    refresh_hash VARCHAR(128) NOT NULL,
    family_id VARCHAR(64) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    revoked_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_auth_session_refresh UNIQUE (refresh_hash),
    CONSTRAINT fk_session_user FOREIGN KEY (user_id) REFERENCES sys_user(id)
);
