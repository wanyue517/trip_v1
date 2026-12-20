-- V046: Add RBAC role column to sys_user and allow null conversation_id on intent_snapshot for manual planning
ALTER TABLE sys_user
    ADD COLUMN role VARCHAR(32) NOT NULL DEFAULT 'USER' AFTER status;

UPDATE sys_user
SET role = 'ADMIN'
WHERE username IN ('linxia', 'admin');

ALTER TABLE intent_snapshot
    MODIFY COLUMN conversation_id BIGINT NULL;
