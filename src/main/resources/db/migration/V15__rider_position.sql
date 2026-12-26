-- Where the rider is while an order is on its way, for the live map on the customer's order page.
-- Only the latest point is kept, and it is emptied when the food is handed over: this is not a travel history.
ALTER TABLE delivery_assignments
    ADD COLUMN rider_latitude   DECIMAL(9, 6) NULL,
    ADD COLUMN rider_longitude  DECIMAL(9, 6) NULL,
    ADD COLUMN rider_located_at DATETIME(6)   NULL;
