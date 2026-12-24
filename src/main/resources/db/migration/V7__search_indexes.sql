-- Indexes shaped for the customer search (see docs/database.md).

-- Browse query: approval_status = APPROVED AND is_active AND city = ? [AND name LIKE ...] ORDER BY name.
-- Equality columns first, then name, so results come out already sorted and the name filter is checked inside the index.
-- It replaces idx_restaurants_city_active (a prefix-subset of it) and idx_restaurants_name (a name search is "contains", which a plain name index cannot serve).
ALTER TABLE restaurants
    ADD KEY idx_restaurants_browse (approval_status, is_active, city, name),
    DROP KEY idx_restaurants_city_active,
    DROP KEY idx_restaurants_name;

-- Price and veg filters ask "does this restaurant have an available item with price in a range / that is not vegetarian?"
-- With price and is_vegetarian in the index, that question is answered from the index alone, without reading table rows.
-- Still starts with category_id, so it also serves the foreign key and "items of category X".
ALTER TABLE menu_items
    ADD KEY idx_menu_items_browse (category_id, is_available, price, is_vegetarian),
    DROP KEY idx_menu_items_category_available;
