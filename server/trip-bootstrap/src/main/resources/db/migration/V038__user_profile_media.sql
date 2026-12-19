-- V038: Add user avatar, profile cover background, and bio fields on sys_user
ALTER TABLE sys_user ADD COLUMN avatar_url VARCHAR(512) NULL;
ALTER TABLE sys_user ADD COLUMN cover_url VARCHAR(512) NULL;
ALTER TABLE sys_user ADD COLUMN bio VARCHAR(255) NULL;
