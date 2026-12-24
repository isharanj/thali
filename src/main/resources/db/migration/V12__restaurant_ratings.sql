-- Running totals of a restaurant's reviews, kept on the restaurant so that a list can show, sort and filter by rating
-- without adding up the reviews table every time. ReviewService adds to them in the same transaction that saves a review.
-- rating_average is computed by MySQL itself, so it can never disagree with the two totals. NULL means "no ratings yet".
ALTER TABLE restaurants
    ADD COLUMN rating_count INT NOT NULL DEFAULT 0,
    ADD COLUMN rating_total INT NOT NULL DEFAULT 0;

UPDATE restaurants r
JOIN (SELECT restaurant_id, COUNT(*) AS reviews, SUM(rating) AS stars FROM reviews GROUP BY restaurant_id) t ON t.restaurant_id = r.id
SET r.rating_count = t.reviews, r.rating_total = t.stars;

ALTER TABLE restaurants
    ADD COLUMN rating_average DECIMAL(2, 1) GENERATED ALWAYS AS (ROUND(rating_total / NULLIF(rating_count, 0), 1)) STORED;
