-- A cover photo for each restaurant, shown on the home page and at the top of its menu. Optional, like menu_items.image_url:
-- either a full https:// address or a path on this site such as /images/food/masala-dosa.jpg.
ALTER TABLE restaurants
    ADD COLUMN image_url VARCHAR(255) NULL;
