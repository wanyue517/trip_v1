-- V043: User daily schedule preferences (schedule_preset, daily_start_time, daily_end_time)
--       and plan_item in-trip execution trace status (PENDING / VISITED / SKIPPED / POSTPONED).

ALTER TABLE user_preference ADD COLUMN schedule_preset VARCHAR(24) NOT NULL DEFAULT 'STANDARD';
ALTER TABLE user_preference ADD COLUMN daily_start_time VARCHAR(8) NOT NULL DEFAULT '09:00';
ALTER TABLE user_preference ADD COLUMN daily_end_time VARCHAR(8) NOT NULL DEFAULT '21:30';

ALTER TABLE plan_item ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'PENDING';
ALTER TABLE plan_item ADD COLUMN visited_at TIMESTAMP NULL;
ALTER TABLE plan_item ADD COLUMN visit_source VARCHAR(24) NULL;
ALTER TABLE plan_item ADD COLUMN postponed_to_day INT NULL;
