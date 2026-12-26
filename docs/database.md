# Database design

MySQL 8, schema owned by Flyway (`src/main/resources/db/migration`). Hibernate only validates it (`ddl-auto: validate`).

| Migration | Contents |
| --- | --- |
| V1 | `users` (first version) |
| V2 | extends `users`; `addresses`, `restaurants`, `menu_categories`, `menu_items` |
| V3 | `coupons`, `carts`, `cart_items` |
| V4 | `orders`, `order_items`, `order_status_history`, `payments` |
| V5 | `delivery_assignments`, `reviews` |
| V6 | `restaurants.approval_status` (PENDING / APPROVED / REJECTED) and its index |
| V7 | search indexes: `idx_restaurants_browse`, `idx_menu_items_browse` (replace three older indexes) |
| V10 | payments: `gateway_order_id`, `refund_reference`, `failure_reason`, status `CANCELLED`, one payment per order, `payment_webhook_events` |
| V9 | pricing and delivery assignment: coupon types `PERCENTAGE`/`FLAT`/`FREE_DELIVERY` and `per_user_limit`, `coupon_redemptions`, the itemized bill columns on `orders`, restaurant `latitude`/`longitude`, `delivery_partner_profiles`, assignment status `ACCEPTED` |
| V8 | order lifecycle: status `CONFIRMED` renamed `ACCEPTED` (check constraints rebuilt, existing rows updated); `orders.version` for optimistic locking; `order_status_history.from_status` check |
| V11 | `restaurants.image_url`: optional cover photo, like `menu_items.image_url` |
| V12 | `restaurants.rating_count`, `rating_total` and the generated column `rating_average` |
| V13 | `coupons.discount_type` widened from 12 to 20 characters: `FREE_DELIVERY` (13) did not fit, so such a coupon could not be saved |
| V14 | `coupons.is_public`: whether the coupon is advertised as an offer; existing coupons stay private |
| V15 | `delivery_assignments.rider_latitude`, `rider_longitude`, `rider_located_at`: the rider's latest position while an order is on its way |

## ER diagram

```mermaid
erDiagram
    users ||--o{ addresses : "has"
    users ||--o{ restaurants : "owns"
    users ||--o| carts : "has one"
    users ||--o{ orders : "places (customer)"
    users ||--o{ delivery_assignments : "delivers (partner)"
    users ||--o{ reviews : "writes"
    users ||--o{ order_status_history : "changes status"
    restaurants ||--o{ menu_categories : "has"
    menu_categories ||--o{ menu_items : "contains"
    restaurants ||--o{ carts : "current cart restaurant"
    restaurants ||--o{ orders : "receives"
    restaurants ||--o{ reviews : "is reviewed in"
    carts ||--o{ cart_items : "contains"
    menu_items ||--o{ cart_items : "added as"
    menu_items ||--o{ order_items : "ordered as (nullable)"
    addresses ||--o{ orders : "delivered to (nullable)"
    coupons ||--o{ orders : "applied to (nullable)"
    orders ||--|{ order_items : "contains"
    orders ||--o{ order_status_history : "logs"
    orders ||--o{ payments : "paid by"
    orders ||--o| delivery_assignments : "assigned as"
    orders ||--o| reviews : "reviewed in"

    users {
        bigint id PK
        varchar email UK
        varchar password_hash
        varchar full_name
        varchar phone
        varchar role "CUSTOMER, RESTAURANT_OWNER, DELIVERY_PARTNER, ADMIN"
        boolean is_active
    }
    addresses {
        bigint id PK
        bigint user_id FK
        varchar label
        varchar line1
        varchar city
        varchar postal_code
        decimal latitude
        decimal longitude
        boolean is_default
    }
    restaurants {
        bigint id PK
        bigint owner_id FK
        varchar name
        varchar cuisine
        varchar city
        decimal delivery_fee
        decimal min_order_amount
        boolean is_open
        boolean is_active
        varchar approval_status "PENDING, APPROVED, REJECTED"
        varchar image_url "optional cover photo"
        int rating_count
        int rating_total
        decimal rating_average "calculated by MySQL"
    }
    menu_categories {
        bigint id PK
        bigint restaurant_id FK
        varchar name "unique per restaurant"
        int sort_order
    }
    menu_items {
        bigint id PK
        bigint category_id FK
        varchar name
        decimal price
        boolean is_vegetarian
        boolean is_available
    }
    carts {
        bigint id PK
        bigint user_id FK,UK
        bigint restaurant_id FK
    }
    cart_items {
        bigint id PK
        bigint cart_id FK
        bigint menu_item_id FK
        int quantity
    }
    coupons {
        bigint id PK
        varchar code UK
        varchar discount_type "PERCENTAGE, FLAT, FREE_DELIVERY"
        decimal discount_value
        decimal min_order_amount
        decimal max_discount
        datetime valid_from
        datetime valid_until
        int usage_limit
        int per_user_limit
        boolean is_active
        boolean is_public
    }
    orders {
        bigint id PK
        bigint customer_id FK
        bigint restaurant_id FK
        bigint delivery_address_id FK
        varchar delivery_address_snapshot
        bigint coupon_id FK
        varchar status
        decimal subtotal
        decimal delivery_fee
        decimal discount_amount
        decimal total_amount
    }
    order_items {
        bigint id PK
        bigint order_id FK
        bigint menu_item_id FK
        varchar item_name "copied at order time"
        decimal unit_price "copied at order time"
        int quantity
        decimal line_total
    }
    order_status_history {
        bigint id PK
        bigint order_id FK
        varchar from_status
        varchar to_status
        bigint changed_by_user_id FK
        varchar note
    }
    payments {
        bigint id PK
        bigint order_id FK
        decimal amount
        varchar method
        varchar status
        varchar transaction_reference UK
    }
    delivery_assignments {
        bigint id PK
        bigint order_id FK,UK
        bigint partner_id FK
        varchar status
        datetime picked_up_at
        datetime delivered_at
        decimal rider_latitude "only while on the way"
        decimal rider_longitude
        datetime rider_located_at
    }
    reviews {
        bigint id PK
        bigint order_id FK,UK
        bigint customer_id FK
        bigint restaurant_id FK
        int rating "1 to 5"
        varchar comment
    }
```

Every table also has `created_at` and `updated_at` (omitted from the diagram). For `order_status_history`, `created_at` is the moment the status changed.

## Key design decisions

- **Money is `DECIMAL(10,2)`**, never `FLOAT`/`DOUBLE`, which cannot represent values like 0.10 exactly. In Java it is `BigDecimal`.
- **Price at time of ordering.** `order_items` copies `item_name` and `unit_price` from the menu item when the order is placed, and stores `line_total`. Later menu price changes or deletions never alter past orders. `cart_items` deliberately has no price: a cart shows the live menu price. `OrderRepositoryIT` tests this.
- **Address snapshot.** `orders.delivery_address_snapshot` keeps the address text, so editing or deleting a saved address does not change where an old order went. The link `delivery_address_id` becomes NULL if the address is deleted (`ON DELETE SET NULL`).
- **Soft delete for users, restaurants.** Rows are deactivated (`is_active`) instead of deleted, so history stays intact. Foreign keys therefore default to `RESTRICT`.
- **Cascade only for owned children:** `cart_items`, `order_items` and `order_status_history` are deleted with their parent. Order items also use `SET NULL` on `menu_item_id`, because the snapshot columns already hold what matters.
- **Enums are stored as text** (`VARCHAR`) with a `CHECK` constraint, so the database rejects values the Java enum doesn't know.
- **Menu items link only to a category.** The restaurant is reached through the category, so an item can't point at one restaurant and a category of another.
- **One assignment and one review per order**, enforced by `UNIQUE (order_id)`.

## Why each index exists

MySQL InnoDB automatically indexes primary keys and unique constraints. Foreign key columns need an index too (for fast joins and for checking the parent row on delete), so each FK is either the first column of a composite index or has its own.

| Table | Index | Why |
| --- | --- | --- |
| users | `uq_users_email` (unique) | Login looks a user up by email, and no two accounts may share one. |
| addresses | `idx_addresses_user (user_id)` | "Show my saved addresses." Also the FK index. |
| restaurants | `idx_restaurants_owner (owner_id)` | Owner dashboard: "my restaurants." Also the FK index. |
| restaurants | `idx_restaurants_browse (approval_status, is_active, city, name)` | The customer search (V7). The first three columns are equality filters that every search applies, so MySQL jumps straight to the matching block of the index; `name` comes last so rows inside a city are already sorted by name (no sort step) and a name filter is checked inside the index before any table row is read. Without a city filter the sort by name needs a sort step, which is fine at this size. Replaced `idx_restaurants_city_active`, which was a subset of it. |
| restaurants | `idx_restaurants_approval_created (approval_status, created_at)` | The admin review queue: "pending restaurants, oldest first." |
| restaurants | `idx_restaurants_cuisine (cuisine)` | Filtering the browse list by cuisine. |
| menu_categories | `uq_menu_categories_restaurant_name (restaurant_id, name)` | Prevents duplicate category names within a restaurant, and serves "categories of restaurant X" as its leftmost column is the FK. |
| menu_items | `idx_menu_items_browse (category_id, is_available, price, is_vegetarian)` | The price and veg filters of the search ask "does this restaurant have an available item in this price range / that is not vegetarian?". With `price` and `is_vegetarian` in the index, MySQL answers from the index alone, without reading menu rows (a covering index). It starts with `category_id`, so it also serves the foreign key and "items of a category". Replaced `idx_menu_items_category_available`, which was a prefix of it. |
| coupons | `uq_coupons_code` (unique) | Applying a coupon looks it up by code; codes must be unique. |
| coupons | `idx_coupons_active_window (is_active, valid_from, valid_until)` | Listing coupons that are currently valid. |
| carts | `uq_carts_user (user_id)` | Guarantees one cart per user and finds the user's cart. |
| carts | `idx_carts_restaurant (restaurant_id)` | FK index. |
| cart_items | `uq_cart_items_cart_menu_item (cart_id, menu_item_id)` | Adding the same dish twice must raise the quantity, not add a second row. Its leftmost column serves "items of cart X". |
| cart_items | `idx_cart_items_menu_item (menu_item_id)` | FK index. |
| orders | `idx_orders_customer_created (customer_id, created_at)` | "My orders, newest first." The index is already sorted, so no extra sort step. |
| orders | `idx_orders_restaurant_status_created (restaurant_id, status, created_at)` | Restaurant dashboard: "new orders for my restaurant", filtered by status, newest first. |
| orders | `idx_orders_address (delivery_address_id)`, `idx_orders_coupon (coupon_id)` | FK indexes. Also let MySQL check quickly whether an address or coupon is still in use. |
| order_items | `idx_order_items_order (order_id)` | Loading the lines of an order. |
| order_items | `idx_order_items_menu_item (menu_item_id)` | FK index; also "how often was this dish ordered." |
| order_status_history | `idx_status_history_order_created (order_id, created_at)` | The timeline of one order, in order. |
| order_status_history | `idx_status_history_user (changed_by_user_id)` | FK index. |
| payments | `idx_payments_order (order_id)` | Payments of an order. Also the FK index. |
| payments | `uq_payments_transaction_reference` | Stops the same gateway transaction being recorded twice. NULLs are allowed (cash on delivery). |
| delivery_assignments | `uq_delivery_assignments_order (order_id)` | One assignment per order; finds the assignment of an order. |
| delivery_assignments | `idx_delivery_assignments_partner_status (partner_id, status)` | A delivery partner's active jobs. Also the FK index. |
| reviews | `uq_reviews_order (order_id)` | One review per order. |
| reviews | `idx_reviews_restaurant_created (restaurant_id, created_at)` | Latest reviews of a restaurant; also the basis for its average rating. Also the FK index. |
| reviews | `idx_reviews_customer (customer_id)` | FK index. |

Deliberately **not** indexed: `users.role` (only four values, so an index would barely narrow the search) and `orders.status` alone (always queried together with a restaurant or customer, which the composite indexes cover).

## How the customer search works

`GET /api/restaurants` is one SQL query, built in `RestaurantSpecifications`:

```sql
SELECT r.* FROM restaurants r
WHERE r.approval_status = 'APPROVED' AND r.is_active = TRUE
  AND r.city = ?                         -- only the filters the client sent are added
  AND r.cuisine = ?
  AND r.name LIKE '%text%' ESCAPE '\'
  AND (r.name LIKE '%q%' OR r.cuisine LIKE '%q%'
       OR EXISTS (... available item whose name LIKE '%q%' ...))                                -- q, the search box
  AND r.rating_average >= ?              -- minRating
  AND EXISTS (SELECT 1 FROM menu_items i JOIN menu_categories c ON c.id = i.category_id
              WHERE c.restaurant_id = r.id AND i.is_available AND i.price BETWEEN ? AND ?)       -- price range
  AND EXISTS (... available item ...) AND NOT EXISTS (... available item AND NOT is_vegetarian)  -- vegOnly
ORDER BY r.name, r.id
LIMIT ? OFFSET ?;                         -- plus one COUNT query for the page totals
```

Why it is efficient:

- **The database does the filtering, sorting and paging.** Nothing is loaded into Java just to be thrown away, and only one page of rows is read.
- **`EXISTS` instead of joining the menu.** A join would repeat a restaurant once per matching dish and need `DISTINCT`; `EXISTS` stops at the first matching dish.
- **Only requested filters become SQL.** No `(? IS NULL OR ...)` placeholders, which stop MySQL from using indexes.
- **Case-insensitive without `lower()`.** MySQL's default collation (`utf8mb4_0900_ai_ci`) already ignores case, so the columns stay usable by indexes.
- **A sort whitelist and a size cap (max 50).** Clients can't sort by arbitrary columns or ask for huge pages. `id` is a second sort key so page boundaries stay stable.
- **The name filter and the search box (`q`) are "contains" (`%text%`).** No B-tree index can seek on a leading wildcard, so they are checked against rows already narrowed by approval, city and cuisine. If the table grows into the millions, switch to a MySQL `FULLTEXT` index.
- **Menu pages:** two queries total (categories, then all items with `join fetch`), grouped in memory, not one query per category.
- **Cart:** one query loads the cart with its restaurant, lines and dishes (`@EntityGraph`), so showing a cart does not fire one query per line.

## Ratings: why the totals are stored on the restaurant

The average could be calculated from `reviews` on every request, but then the search would have to add up reviews for every restaurant just to sort by rating. Instead each restaurant row keeps two running totals:

- `rating_count` and `rating_total` (the sum of all stars). Saving a review adds to both in the same transaction, so either the review and the totals are stored or neither is.
- `rating_average` is a **generated column**: MySQL calculates `rating_total / rating_count` itself, so it cannot disagree with the totals. It is `NULL` while there are no ratings.

Two details matter when several customers review the same restaurant at once:

- **No lost ratings.** The update says `rating_count = rating_count + 1`, so the database does the adding. Reading the number in Java and writing it back could lose one. For the same reason the `Restaurant` entity maps these columns as read-only: an owner saving their details cannot overwrite them with old values.
- **No deadlock.** `ReviewService` updates the totals before it inserts the review. The update locks the restaurant row, so the second customer waits. The other way round, both inserts would first share a lock on that row (foreign key check) and then each wait for the other to let go.

`UNIQUE (order_id)` on `reviews` is the last line of defence if someone presses "Send review" twice at the same moment.

## Orders: how the tables work together

- **`orders.version`** (V8) makes updates *optimistic*: Hibernate runs `UPDATE orders SET ..., version = 4 WHERE id = ? AND version = 3`. If a second person changed the order in between, zero rows match and the second change fails with a clear 409 instead of silently overwriting the first.
- **`order_status_history`** gets one row per change in the same transaction as the change (`from_status` is NULL for the first row). `idx_status_history_order_created (order_id, created_at)` serves "show the timeline of this order" as a single index range scan.
- **Checkout locks the cart row** (`SELECT ... FOR UPDATE` on `carts`, found through `uq_carts_user`) so two simultaneous checkouts of the same cart are serialized; the second finds an empty cart.
- **Order lists** are served by `idx_orders_customer_created (customer_id, created_at)` for customers and `idx_orders_restaurant_status_created (restaurant_id, status, created_at)` for restaurants, so a page of "newest orders, optionally one status" needs no sorting.

## Pricing and delivery assignment (V9)

**The bill is stored on the order.** `orders` keeps every line of the itemized bill as its own column: `subtotal`, `discount_amount`, `delivery_fee`, `delivery_discount`, `gst_rate`, `gst_amount`, `total_amount` and `coupon_code`. `total = (subtotal - discount_amount) + (delivery_fee - delivery_discount) + gst_amount`. Storing the GST *rate* as well as the amount means changing the configured rate later never changes a past bill, and the check constraint `ck_orders_money` stops a discount larger than what it applies to.

**Coupon usage is counted, not incremented.** The old `coupons.times_used` counter is dropped. Each use is a row in `coupon_redemptions`, and "how many times was it used" is a count that ignores orders in status `CANCELLED`, so cancelling gives the use back with no extra bookkeeping to forget. `uq_coupon_redemptions_order` allows one coupon per order. `idx_coupon_redemptions_coupon_user (coupon_id, user_id)` serves both questions with one index: the leftmost column answers the overall count, both columns answer the per-customer count. `idx_coupon_redemptions_user (user_id)` is the foreign-key index. Checkout locks the coupon row (`SELECT ... FOR UPDATE`) so two customers cannot both take the last use. The check constraints `ck_coupons_value` and `ck_coupons_limits` keep nonsense out (a PERCENTAGE above 100, a FLAT of 0, a limit of 0).

**Delivery partners.** `delivery_partner_profiles` holds a partner's last position and on-duty flag, one row per partner (`uq_partner_profiles_user`); it is separate from `users` because only partners have these fields. `idx_partner_profiles_available (is_available)` finds everyone on duty. The number of unfinished deliveries per partner is one grouped query served by the existing `idx_delivery_assignments_partner_status (partner_id, status)`. Restaurants gain nullable `latitude`/`longitude` for the NEAREST strategy.

**The rider's live position (V15)** is stored on the delivery, not on the partner's profile, because it belongs to one order: it is written only while the status is `PICKED_UP` and emptied at hand-over. Only the latest point is kept, so there is no travel history to protect. It is saved with a single `UPDATE ... WHERE id = ? AND status = 'PICKED_UP'`: loading the row and saving it back could overwrite a "delivered" that happens at the same moment. No new index is needed; the row is found by its primary key.

## Payments (V10)

**Three Razorpay ids, three columns.** `gateway_order_id` is Razorpay's id for the payment order created at checkout (`order_xxx`); `transaction_reference` (older column) is Razorpay's payment id once the customer has paid (`pay_xxx`); `refund_reference` is the refund id (`rfnd_xxx`). All of Razorpay's ids are unique (`uq_payments_gateway_order`, `uq_payments_transaction_reference`), which is also how a webhook finds our payment: by `gateway_order_id` for payment events and by `transaction_reference` for refund events, both single-row index lookups. A constraint (`ck_payments_gateway`) forbids a cash-on-delivery payment from having a gateway order.

**One payment per order.** `uq_payments_order` replaces the old plain index on `order_id` (it serves the foreign key too). A failed attempt does not need a second row: Razorpay lets the customer retry on the same payment order, so the same row goes `FAILED` -> `PAID`.

**Idempotent webhooks.** `payment_webhook_events` stores the id of every webhook event handled, with a UNIQUE key on `event_id` (`uq_webhook_events_event_id`). The row is inserted in the same transaction as the payment change, so it exists if and only if the change was made. If the same event arrives twice at once, the unique key lets only one transaction commit; the other gets a constraint violation, rolls back and is answered as a duplicate. No application-level lock is needed.

**Status rules** live in `PaymentStatus.allowedNext()` and are enforced by the `Payment` entity; the database additionally restricts the column to the five valid values (`ck_payments_status`).
