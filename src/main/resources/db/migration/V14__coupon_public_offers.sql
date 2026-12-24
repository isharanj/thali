-- Which coupons are advertised to everyone on the offers list. Off by default: a code that was given to a few people must
-- not become public just because this column was added.
ALTER TABLE coupons
    ADD COLUMN is_public BOOLEAN NOT NULL DEFAULT FALSE;
