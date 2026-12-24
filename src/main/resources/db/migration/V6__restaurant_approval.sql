-- New restaurants start PENDING and become visible to customers only after an admin approves them.
ALTER TABLE restaurants
    ADD COLUMN approval_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    ADD CONSTRAINT ck_restaurants_approval CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    ADD KEY idx_restaurants_approval_created (approval_status, created_at);
