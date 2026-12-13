-- V013: Add user actual booking fields on transport_leg and custom hotel override on city_stop
-- Strictly MySQL 8 & H2 compatible

ALTER TABLE transport_leg ADD COLUMN actual_carrier_no VARCHAR(32);
ALTER TABLE transport_leg ADD COLUMN actual_price DECIMAL(10, 2);
ALTER TABLE transport_leg ADD COLUMN departure_time VARCHAR(32);

ALTER TABLE city_stop ADD COLUMN custom_hotel_name VARCHAR(120);
ALTER TABLE city_stop ADD COLUMN custom_hotel_lat DECIMAL(10, 6);
ALTER TABLE city_stop ADD COLUMN custom_hotel_lng DECIMAL(10, 6);
