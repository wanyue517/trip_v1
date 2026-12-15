-- V019: Support passive background dwell-time visit detection & user footprint self-correction
-- Strictly MySQL 8 & H2 compatible

ALTER TABLE checkin_record ADD COLUMN dwell_minutes INT NOT NULL DEFAULT 0;
ALTER TABLE checkin_record MODIFY COLUMN trip_id BIGINT NULL;
ALTER TABLE checkin_record MODIFY COLUMN node_key VARCHAR(64) NULL;
