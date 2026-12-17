-- V029: Add arrival_time to transport_leg for exact user-imported ticket alignment
ALTER TABLE transport_leg ADD COLUMN arrival_time VARCHAR(16) NULL;
