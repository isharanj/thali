# Thali

[![CI](https://github.com/isharanj/thali/actions/workflows/ci.yml/badge.svg)](https://github.com/isharanj/thali/actions/workflows/ci.yml)

**Thali** is a food delivery web app: customers browse restaurants and order food, restaurant owners accept and prepare orders, delivery partners bring them, and an admin approves restaurants. Orders update live in the browser.

Built as a portfolio project with **Java 21, Spring Boot 3, MySQL 8, Spring Security (JWT), WebSocket/STOMP, Flyway, Razorpay (test mode)** and a plain HTML/CSS/JavaScript frontend (no framework, no build step).

**Live demo:** <https://thali-production.up.railway.app> (use the demo buttons on the login page)

## Screenshots

| Front page | Footer |
| --- | --- |
| ![Front page](docs/screenshots/front-page.png) | ![Footer of the front page](docs/screenshots/front-page-footer.png) |

| Restaurants and filters | Menu and cart |
| --- | --- |
| ![Home page](docs/screenshots/home.png) | ![Menu and cart](docs/screenshots/menu-cart.png) |

| Live order tracking | Owner dashboard |
| --- | --- |
| ![Order tracking](docs/screenshots/order-tracking.png) | ![Owner dashboard](docs/screenshots/owner-dashboard.png) |

## What it does

- **Customers:** search by dish, restaurant or cuisine, filter by city, price range, rating and veg-only, browse menus with photos, fill a one-restaurant cart, see the current offers and what each would save, apply coupons, see an itemized bill with GST, pay online (Razorpay) or cash on delivery, follow the order live with the rider on a map, and rate it once it is delivered.
- **Restaurant owners:** manage restaurants and menus, accept or reject incoming orders, mark them as preparing, and offer them to delivery partners.
- **Delivery partners:** go on duty, share a location, accept a delivery, pick it up and mark it delivered.
- **Admins:** approve or reject restaurants, manage coupons and choose which ones are advertised as offers.

## Tech stack

| Area | Choice |
| --- | --- |
| Backend | Java 21, Spring Boot 3.3 (Web, Data JPA, Security, Validation, WebSocket) |
| Database | MySQL 8.4, schema owned by Flyway migrations |
| Auth | JWT, BCrypt password hashes, role-based access |
| Realtime | WebSocket with STOMP (simple in-memory broker) |
| Payments | Razorpay test mode: signature verification, idempotent webhook, refunds |
| AI assistant | Google Gemini with tool calling (optional) |
| API docs | springdoc-openapi (Swagger UI) |
| Tests | JUnit 5, Mockito, Testcontainers (MySQL), MockMvc |
| Frontend | Plain HTML, CSS and ES modules served by Spring Boot |

## Architecture

```mermaid
flowchart LR
    Browser["Browser<br/>HTML / CSS / JS"] -- "REST + JWT" --> Controllers
    Browser -- "WebSocket (STOMP)<br/>/topic/orders/{id}" --> WS["WebSocket config<br/>+ auth interceptor"]

    subgraph App["Spring Boot app"]
        Controllers["controller<br/>(REST, validation)"] --> Services["service<br/>(business rules)"]
        Services --> Repos["repository<br/>(Spring Data JPA)"]
        Services --> Patterns["pattern<br/>State, Strategy,<br/>Factory, Observer"]
        Services --> Pay["payment<br/>(Razorpay gateway)"]
        Services --> Ai["assistant<br/>(Gemini client)"]
        Patterns -- "status change event" --> Observers["observers<br/>(notify, WebSocket push)"]
        Observers --> WS
        Security["security<br/>(JWT filter)"] -.-> Controllers
    end

    Repos --> DB[("MySQL 8<br/>Flyway migrations")]
    Pay <--> Razorpay["Razorpay<br/>(checkout + webhook)"]
    Ai --> Gemini["Google Gemini"]
```

Layered: `controller -> service -> repository`. Controllers never touch repositories, DTOs sit at the API boundary, and entities are never exposed.

## Run it locally

You need **Docker** (and JDK 21 + Maven 3.9 only if you run the app outside Docker).

```bash
cp .env.example .env     # PowerShell: copy .env.example .env
# edit .env: set DB_PASSWORD, DB_ROOT_PASSWORD and JWT_SECRET (32+ characters)
docker compose --profile app up --build
```

Open <http://localhost:8080>. This starts MySQL and the app together, and loads the demo data (below). Razorpay keys are optional; without them cash on delivery works and card/UPI checkout answers 503.

**Without Docker for the app** (faster edit-run cycle): `docker compose up -d` starts only MySQL, then load `.env` into your shell and run `mvn spring-boot:run`:

- PowerShell: `Get-Content .env | Where-Object { $_ -match '^\s*[^#].*=' } | ForEach-Object { $k,$v = $_ -split '=',2; Set-Item "env:$k" $v }`
- bash: `set -a; source .env; set +a`

Flyway creates the tables on startup.

### Demo data

Start with the `demo` profile (`SPRING_PROFILES_ACTIVE=demo`; the Docker command above already does) to fill an **empty** database with 10 approved restaurants, 80 menu items (each with a photo), sample ratings, three public offers (`THALI50`, `SHIPFREE`, `FLAT75`) and a login for a customer (with a saved address), a restaurant owner and a delivery partner. The data itself is in `config/DemoMenus.java`, `config/DemoReviews.java` and `config/DemoOfferSeeder.java`. The demo customer also gets one delivered order that is waiting for a rating (My orders). Starting again never duplicates anything. These are public throwaway accounts, so never use the profile in production.

If your database was filled by an older version of the demo data, it keeps the old restaurants without photos. To get the new ones, start with an empty database.

| Role | Email | Password |
| --- | --- | --- |
| Customer | `customer@demo.thali` | `Demo@1234` |
| Restaurant owner | `owner@demo.thali` | `Demo@1234` |
| Delivery partner | `partner@demo.thali` | `Demo@1234` |

The login page shows a button for each of these accounts, so nobody has to type them.

There is **no demo admin**, because these passwords are public and an admin can change the whole site. To get an admin, set `ADMIN_EMAIL` and `ADMIN_PASSWORD` (8+ characters) in `.env`; the account is created at the next start.

Try this: log in as the customer, order from "Spice Route", then log in as the owner (another browser or a private window) to accept it, and watch the customer's order page update live.

To see the **live map**, continue: as the owner click "start preparing", then log in as the delivery partner, accept the delivery and click "Picked up from restaurant". The demo rider now rides from the restaurant to the customer in about 90 seconds, moved by `config/DemoRiderSimulator.java`. The simulated way has turns but does not follow the real streets. Finish with "Mark delivered".

## API documentation (Swagger UI)

With the app running:

- Swagger UI: <http://localhost:8080/swagger-ui.html>
- OpenAPI JSON: <http://localhost:8080/v3/api-docs>

To call protected endpoints: use `POST /api/auth/login` in Swagger UI, copy the `token` from the response, click **Authorize** and paste it. The tables further down describe the same endpoints with their rules.

## Tests and CI

- `mvn test` runs unit tests (no Docker needed).
- `mvn verify` also runs the integration tests against a throwaway MySQL container (Docker must be running).
- `mvn verify` also builds the **JaCoCo coverage report** at `target/site/jacoco/index.html` and fails if line coverage of the service layer (`com.thali.service`) is below 70%.
- **GitHub Actions** (`.github/workflows/ci.yml`) runs `mvn verify` on every push and pull request, using Testcontainers MySQL on the runner's Docker. The coverage report is uploaded as a build artifact (`jacoco-report`) and the service-layer percentage is shown on the run's summary page. The badge at the top shows the latest result.

## Database

The schema, ER diagram and the reason for each index are in **[docs/database.md](docs/database.md)**. Schema changes only go through Flyway migrations in `src/main/resources/db/migration`.

## Deploy

The app ships as a Docker image (see `Dockerfile`): a multi-stage build, a small JRE image, a non-root user. It reads everything from environment variables and listens on the platform's `PORT`.

**Variables to set on any host**

| Variable | Value |
| --- | --- |
| `DB_URL` | `jdbc:mysql://HOST:PORT/DATABASE` (JDBC format, not the `mysql://` URL some platforms show) |
| `DB_USERNAME`, `DB_PASSWORD` | the database user |
| `JWT_SECRET` | a long random string (`openssl rand -base64 48`) |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | creates the first admin at startup |
| `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | optional, test-mode keys |
| `GEMINI_API_KEY` | optional, switches the AI assistant on; read "AI assistant" first. Also optional: `GEMINI_MODEL`, `ASSISTANT_MESSAGES_PER_MINUTE`, `ASSISTANT_MESSAGES_PER_DAY` |
| `SPRING_PROFILES_ACTIVE` | `demo` only if you want the demo restaurants and the public demo accounts (no admin) on this instance |

The platform's proxy receives `https` and passes plain `http` to the app. `server.forward-headers-strategy: framework` makes the app read the original address from the `X-Forwarded-*` headers; without it the live-updates WebSocket would be refused as coming from another site.

Set the platform's health check path to `/api/health`. The first start runs the Flyway migrations on the empty database.

### Railway (app and managed MySQL)

1. Push the repository to GitHub. In Railway choose **New Project -> Deploy from GitHub repo**; it finds the `Dockerfile`.
2. In the same project click **New -> Database -> MySQL**.
3. Open the app service -> **Variables** and add `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` using references to the MySQL service, for example:
   - `DB_URL` = `jdbc:mysql://${{MySQL.MYSQLHOST}}:${{MySQL.MYSQLPORT}}/${{MySQL.MYSQLDATABASE}}`
   - `DB_USERNAME` = `${{MySQL.MYSQLUSER}}`
   - `DB_PASSWORD` = `${{MySQL.MYSQLPASSWORD}}`
4. Add `JWT_SECRET`, `ADMIN_EMAIL`, `ADMIN_PASSWORD` (and the Razorpay keys if you use them).
5. In **Settings -> Networking** generate a public domain, and set the health check path to `/api/health`.

Check the variable names against what your MySQL service shows on its **Variables** tab; Railway may change them.

**Automatic deploys.** Every push to `main` goes live by itself: GitHub Actions runs all tests first, and only if they pass does Railway build and publish the new version. If the tests fail, the version that is online stays online. To set this up for your own copy:

1. In Railway's account settings, connect your GitHub account, and install the Railway GitHub app for this repository only.
2. In the app service open **Settings -> Source**, connect the repository and choose the branch `main`.
3. In the same place switch on **Wait for CI**. Without it Railway deploys every push at once, also when a test fails.

### Render

Render's managed databases are PostgreSQL, so MySQL has to come from somewhere else:

1. Create a MySQL 8 database with a provider such as Railway (above, using its public connection details) or a paid Aiven plan (its free MySQL plan ended in December 2026), and note its host, port, database, user and password.
2. In Render choose **New -> Web Service**, connect the repository, and set **Runtime** to **Docker**.
3. Add the variables from the table above, with `DB_URL` pointing to your MySQL host. If the provider requires TLS, append `?sslMode=REQUIRED` to `DB_URL`.
4. Set **Health Check Path** to `/api/health`.

Free tiers sleep when idle, so the first request after a pause is slow. Razorpay can only reach a public URL, so after deploying set the webhook to `https://<your-host>/api/payments/razorpay/webhook`.

---

## Code layout

| Package | Purpose |
| --- | --- |
| `config` | Spring configuration (security, etc.) |
| `controller` | REST endpoints |
| `service` | Business logic |
| `repository` | Spring Data JPA repositories |
| `model` | JPA entities |
| `dto` | Request/response objects |
| `exception` | Custom exceptions and the global handler |
| `pattern` | Design pattern implementations |
| `assistant` | The connection to the AI provider (Gemini) |

### Errors

Every error returns the same JSON shape (`timestamp`, `status`, `error`, `message`, `path`, `details`), produced by `GlobalExceptionHandler`.

## API overview

| Method and path | Auth | Purpose |
| --- | --- | --- |
| `GET /api/health` | public | Liveness check |
| `POST /api/auth/register` | public | Create an account (role `CUSTOMER` by default; `RESTAURANT_OWNER` and `DELIVERY_PARTNER` allowed; `ADMIN` is refused). Returns a JWT. |
| `POST /api/auth/login` | public | Email + password, returns a JWT |
| `GET /api/auth/demo-accounts` | public | The demo logins behind the buttons on the login page; empty unless the `demo` profile is active |
| `GET /api/users/me` | any logged-in user | The logged-in user's profile |
| `GET /api/restaurants` | public | Search approved, active restaurants (filters and paging below) |
| `GET /api/restaurants/nearest-city?latitude=&longitude=` | public | The city of the closest restaurant: `{city, distanceKm, nearby}`; `nearby` is false beyond 50 km |
| `GET /api/restaurants/{id}/menu` | public | Menu of an approved restaurant: categories with available items |
| `GET /api/restaurants/{id}/reviews?page=&size=` | public | Reviews of an approved restaurant, newest first |
| `POST /api/orders/{id}/review` | `CUSTOMER` | Rate an own, delivered order once (see "Ratings and reviews") |
| `GET /api/addresses` | `CUSTOMER` | The caller's saved addresses (default first) |
| `POST /api/addresses` | `CUSTOMER` | Save a delivery address |
| `POST /api/orders` | `CUSTOMER` | Checkout: turn the cart into an order (`addressId`, `paymentMethod`, optional `notes`) |
| `GET /api/orders?page=&size=` | `CUSTOMER` | The caller's orders, newest first |
| `GET /api/orders/{id}` | `CUSTOMER` | One of the caller's orders with its status timeline |
| `GET /api/orders/{id}/tracking` | `CUSTOMER` | The points on the live map: restaurant, delivery address and, only while the order is on its way, the rider |
| `POST /api/orders/{id}/cancel` | `CUSTOMER` | Cancel (only while `PLACED` or `ACCEPTED`); optional `{"reason": "..."}`. A paid order is refunded |
| `POST /api/orders/{id}/payment/verify` | `CUSTOMER` | After Razorpay Checkout succeeds: send `razorpayOrderId`, `razorpayPaymentId`, `razorpaySignature`; the server verifies the signature and marks the order paid |
| `POST /api/payments/razorpay/webhook` | public, but needs a valid `X-Razorpay-Signature` | Called by Razorpay's servers; idempotent (see "Payments") |
| `GET /api/owner/orders?status=&page=&size=` | `RESTAURANT_OWNER` | Orders of the owner's restaurants |
| `GET /api/owner/orders/{id}` | `RESTAURANT_OWNER` | One order of the owner's restaurants |
| `POST /api/owner/orders/{id}/accept`, `/reject`, `/start-preparing` | `RESTAURANT_OWNER` | Move the order along (reject takes an optional reason) |
| `POST /api/owner/orders/{id}/assign` | `RESTAURANT_OWNER` | Offer a `PREPARING` order to a delivery partner again (or for the first time); not possible once a partner accepted |
| `GET /api/cart/quote?couponCode=` | `CUSTOMER` | The itemized bill checkout would produce now, optionally with a coupon. Saves nothing |
| `GET /api/offers` | public | Coupons an admin made public that can be used right now (see "Offers") |
| `GET /api/cart/offers` | `CUSTOMER` | The same offers checked against the caller's cart: what each saves, or why it does not apply yet |
| `GET /api/admin/coupons`, `POST /api/admin/coupons` | `ADMIN` | List / create coupons |
| `POST /api/admin/coupons/{id}/deactivate` | `ADMIN` | Switch a coupon off |
| `GET /api/delivery/profile`, `PUT /api/delivery/profile` | `DELIVERY_PARTNER` | Position (`latitude`, `longitude`) and on-duty switch (`available`) |
| `POST /api/delivery/orders/{id}/accept` | `DELIVERY_PARTNER` | Step 1: accept an offered delivery |
| `POST /api/delivery/orders/{id}/pick-up` | `DELIVERY_PARTNER` | Step 2: collect the food (order becomes `OUT_FOR_DELIVERY`); needs step 1 |
| `PUT /api/delivery/orders/{id}/position` | `DELIVERY_PARTNER` | Between steps 2 and 3: where the partner is now (`latitude`, `longitude`); 409 at any other time |
| `POST /api/delivery/orders/{id}/deliver` | `DELIVERY_PARTNER` | Step 3: hand it to the customer (order becomes `DELIVERED`) |
| `GET /api/assistant/status` | public | `{"available": true}` if a Gemini key is set; the chat button only shows then |
| `POST /api/assistant/messages` | `CUSTOMER` | Ask the AI assistant (see "AI assistant") |
| `GET /api/cart` | `CUSTOMER` | The caller's cart with line totals and subtotal |
| `POST /api/cart/items` | `CUSTOMER` | Add an item (`menuItemId`, `quantity` 1-50, optional `replaceCart`) |
| `PUT /api/cart/items/{menuItemId}` | `CUSTOMER` | Set an item's quantity |
| `DELETE /api/cart/items/{menuItemId}` | `CUSTOMER` | Remove one item |
| `DELETE /api/cart` | `CUSTOMER` | Empty the cart |
| `GET /api/owner/restaurants/{id}/menu` | `RESTAURANT_OWNER` | Full menu of own restaurant, including items switched off |
| `PATCH /api/owner/restaurants/{id}/menu-items/{itemId}/availability` | `RESTAURANT_OWNER` | Switch a dish on or off (`{"available": false}`) |
| `POST /api/owner/restaurants` | `RESTAURANT_OWNER` | Create a restaurant (starts `PENDING`); optional cover photo in `imageUrl`, an `http(s)://` address or a path starting with `/images/` |
| `GET /api/owner/restaurants` | `RESTAURANT_OWNER` | The caller's own restaurants |
| `PUT /api/owner/restaurants/{id}` | `RESTAURANT_OWNER` | Edit own restaurant (someone else's is a 404) |
| `POST /api/owner/restaurants/{id}/categories` | `RESTAURANT_OWNER` | Add a menu category to own restaurant |
| `POST /api/owner/restaurants/{id}/menu-items` | `RESTAURANT_OWNER` | Add a menu item to own restaurant |
| `PUT /api/owner/restaurants/{id}/menu-items/{itemId}` | `RESTAURANT_OWNER` | Edit own menu item (price, availability, ...) |
| `GET /api/admin/restaurants?status=PENDING` | `ADMIN` | Restaurants awaiting review |
| `POST /api/admin/restaurants/{id}/approve` and `/reject` | `ADMIN` | Decide on a pending restaurant |
| `GET /api/delivery/assignments` | `DELIVERY_PARTNER` | Only the caller's own deliveries |
| `GET /api/owner/reports?from=&to=&restaurantId=` | `RESTAURANT_OWNER` | Revenue per day, top dishes, busiest hours, average delivery time for own restaurants (see "Reports") |
| `GET /api/admin/reports?from=&to=&restaurantId=` | `ADMIN` | The same report across all restaurants |

### Searching restaurants

`GET /api/restaurants` takes optional query parameters, all combined with AND:

| Parameter | Meaning |
| --- | --- |
| `q` | the search box: this text appears in the restaurant's name, its cuisine or the name of a dish that is available now (case-insensitive) |
| `name` | restaurant name contains this text (case-insensitive) |
| `cuisine`, `city` | exact match (case-insensitive) |
| `vegOnly=true` | pure-veg restaurants: every available dish is vegetarian |
| `minPrice`, `maxPrice` | restaurant has at least one available dish priced in this range |
| `minRating` | average rating of at least this (1 to 5); restaurants nobody has rated are left out |
| `sortBy` | `NAME` (default), `DELIVERY_FEE`, `MIN_ORDER`, `NEWEST`, `RATING` (use with `descending=true`) |
| `descending` | `true` for reverse order (default `false`) |
| `page`, `size` | page number from 0 (default 0), page size 1-50 (default 10) |

The response is `{content, page, size, totalElements, totalPages}`. Example: `/api/restaurants?q=dosa&city=Pune&vegOnly=true&size=5`. Each restaurant carries an `imageUrl` for its cover photo (`null` if it has none). The query is a single SQL statement; see "How the customer search works" in [docs/database.md](docs/database.md).

### Cart rules

- A customer has one cart, and it holds items from **one restaurant at a time**.
- Adding a dish from another restaurant returns **409** with `"code": "CART_RESTAURANT_CONFLICT"`. The frontend should ask "clear your cart?" and, if the customer agrees, repeat the request with `"replaceCart": true`, which empties the old cart first.
- Only available dishes of approved, active and open restaurants can be added. At most 50 of one dish.
- The cart shows today's menu price. The price is only copied when an order is placed (next step).

### Ratings and reviews

`POST /api/orders/{id}/review` with `{"rating": 4, "comment": "Hot and fresh"}` (1 to 5 stars, the comment is optional, up to 1000 characters).

- A review belongs to an **order**, not directly to a restaurant. Only the customer of that order can write it, only after it is `DELIVERED`, and only once (409 otherwise). So every rating comes from someone who really got the food.
- Restaurants carry `rating` (average with one decimal, `null` while there are none) and `ratingCount`. How these stay correct is described in [docs/database.md](docs/database.md).
- Reviews are public, so they show a short name ("Asha K."). An order's own response contains its `review`, which the customer and the restaurant's owner can see.
- Reviews cannot be edited or deleted yet.

### AI assistant

`POST /api/assistant/messages` with `{"message": "Something spicy and vegetarian under 250 rupees"}` answers `{"reply": "..."}`. To continue a conversation, send the earlier lines along: `"history": [{"role": "CUSTOMER", "text": "..."}, {"role": "ASSISTANT", "text": "..."}]` (at most 10; the server stores no chats). In the browser this is the "Ask Thali" button on the customer pages (`js/assistant.js`).

- **How it works:** the model cannot reach the database. It gets a list of **tools** (find dishes, find restaurants, get a menu, list offers, list the customer's own latest orders). It asks for one, `AssistantService` runs it through the normal services and sends the result back, until the model can answer (at most 4 rounds).
- **Read only:** no tool can change a cart or place, pay for or cancel an order.
- **Own data only:** the customer comes from the login token, never from the model, so no question can reach someone else's orders.
- **What leaves the server:** the customer's messages and the tool results go to Google. Tools leave out names, addresses, phone numbers and positions, but customers can type anything.
- **Limits:** 5 messages per customer per minute and 200 per day for everyone together (`ASSISTANT_MESSAGES_PER_MINUTE`, `ASSISTANT_MESSAGES_PER_DAY`), counted in memory, so they restart with the app. One message can cost up to 5 calls of Google's quota.
- **The chat box** keeps the conversation in the browser tab only (`sessionStorage`) and forgets it after logging out. Guests are asked to log in. Answers are shown as plain text, never as HTML.
- **Errors:** 503 `ASSISTANT_NOT_CONFIGURED` without a key, 429 `ASSISTANT_BUSY` when a limit or Google's quota is reached, 502 `ASSISTANT_UNAVAILABLE` when Gemini fails. The rest of the app is not affected.
- **Before you use a free-tier key on a public site**, read [Google's terms](https://ai.google.dev/gemini-api/terms): free-tier chats may be read by people and used to improve Google's products, and apps offered to users in the EEA, the UK or Switzerland need the paid tier.

### Roles and access

| Role | Can do |
| --- | --- |
| `CUSTOMER` | Manage own cart, addresses and profile, place and follow own orders, cancel before preparing (browsing and menus are public) |
| `RESTAURANT_OWNER` | Manage only their own restaurants and menus; accept, reject and prepare orders of their restaurants |
| `DELIVERY_PARTNER` | See only deliveries assigned to them and confirm their delivery |
| `ADMIN` | Approve or reject restaurants |

Rules live in `SecurityConfig` (one URL prefix per role: 401 when not logged in, 403 for the wrong role) and in the services (ownership: other people's records are reported as 404). Registration refuses `ADMIN`. To create the first admin, set `ADMIN_EMAIL` and `ADMIN_PASSWORD` (min. 8 characters) before starting the app; the account is created at startup if it does not exist.

Send the token on protected requests as `Authorization: Bearer <token>`. Tokens are signed with `JWT_SECRET` and last `JWT_EXPIRATION_MINUTES` (default 60). Passwords are stored as BCrypt hashes. Errors: 400 invalid input, 401 missing/invalid token or bad login, 403 not allowed, 409 conflict (e.g. email already registered).

Try it (PowerShell):

```
curl.exe -X POST http://localhost:8080/api/auth/register -H "Content-Type: application/json" -d "{\"email\":\"asha@example.com\",\"password\":\"Secret123!\",\"fullName\":\"Asha Rao\"}"
```

## Frontend

Plain HTML, CSS and JavaScript (ES modules, `fetch`), no framework and no build step. Everything lives in
`src/main/resources/static` and Spring Boot serves it, so after `mvn spring-boot:run` open <http://localhost:8080>.

| Page | File | Who |
|---|---|---|
| **Front page (`/`)**, "Pick your craving": five dishes, one full screen each, with animated changes, then all five as tiles and the current offers | `tour.html` + `js/tour.js` | anyone browses, customers add |
| Restaurants: search by dish or restaurant, dish shortcuts, offers, filters (city, price range, rating, veg-only), sort, paging | `index.html` + `js/home.js` | anyone |
| Restaurant menu with photos, search within the menu, cart beside it, reviews | `restaurant.html` + `js/restaurant.js` | anyone browses, customers add |
| Cart and checkout (quantities, offers and coupons, address, payment, notes) | `cart.html` + `js/cart.js` | customer |
| Live order tracking with a map, rating a delivered order | `order.html` + `js/order.js` | customer |
| Order history | `orders.html` + `js/orders.js` | customer |
| Dashboard: incoming orders (accept / reject / prepare), restaurants and menu | `owner.html` + `js/owner.js` | restaurant owner |
| Deliveries: on/off duty, location, accept, picked up, delivered | `delivery.html` + `js/delivery.js` | delivery partner |
| Approve restaurants, manage coupons and public offers | `admin.html` + `js/admin.js` | admin |
| Log in / sign up, one-click demo logins | `auth.html` + `js/auth.js` | anyone |
| Photo credits: author and licence of every photo | `credits.html` + `js/credits.js` | anyone |

Shared code: `js/api.js` (fetch wrapper, token storage), `js/ui.js` (safe element builder, header, icons, photos, dialogs, toasts),
`js/add-to-cart.js` (adding a dish, with the "start a new cart?" question), `js/bill.js`, `js/payment.js` (Razorpay Checkout), `js/stomp-lite.js` (tiny STOMP client), `js/tracking-map.js` (live map), `js/location-sharing.js` (rider's GPS), `js/assistant.js` (chat with the AI assistant), `css/style.css`.
Two libraries, kept as files in the project: `js/vendor/leaflet` ([Leaflet](https://leafletjs.com) 1.9.4, BSD-2 licence) draws the map, and `js/vendor/gsap` ([GSAP](https://gsap.com) 3.15.1 with ScrollTrigger, [standard "no charge" licence](https://gsap.com/standard-license)) moves things on `tour.html`. Only the page that needs a library loads it.

How it works:

- **Look:** all colours, spacing and dark mode are CSS variables at the top of `style.css`. Dark mode follows the device setting. Under 720px the menu becomes a tab bar at the bottom of the screen.
- **Photos and fonts** are files in this project (`images/`, `css/fonts/`), so the pages do not depend on another site (the one exception is the map, see below). The photos have free licences that require naming the author, which is what `credits.html` is for: when you add or replace a photo, update that page too. A dish or restaurant without a photo shows a coloured tile with its initial.
- **Front page (`tour.html`):** `FrontPageConfig` forwards `/` to it; the restaurant list stays at `/index.html`. It has a header and footer of its own (`js/tour-frame.js`, built from the same pieces in `js/ui.js` as every other header): see-through over the first dish, a solid bar further down. `js/tour-worlds.js` holds the words and ingredient positions of the five dishes, the colours are in `css/tour.css` under `[data-world]`, `js/tour-stage.js` animates the change from one to the next, and `js/tour.js` connects them to the API. Each dish is found by name on a real menu, so prices, restaurants and offers are live; a dish nobody sells turns its button into a search. When the customer's city is known, only restaurants there count. Only one change runs at a time: a click during a change speeds it up and the latest click wins. With "reduce motion" switched on, or if GSAP cannot load, dishes are swapped without animation.
- **Your city:** the restaurant list asks the browser for the customer's position once per visit (the browser asks for permission); the front page only does so after a press on "Find my city", or by itself when permission was given earlier. The page rounds it to about 1 km and gets the closest delivery city from `GET /api/restaurants/nearest-city`. The position is not stored and not sent to any other service. The city found or typed is remembered in `sessionStorage`; without permission the customer types it, as before.
- **Login:** the JWT is kept in `localStorage` and sent as `Authorization: Bearer ...`. A 401 clears it and returns to the login page.
- **Safety:** server data is only ever inserted as text (never `innerHTML`), so a restaurant named `<script>` is just shown as text. A test (`StaticAssetsTest`) fails the build if `innerHTML` and similar calls appear.
- **Live tracking:** the order page opens a WebSocket to `/ws` and speaks STOMP. The JWT is sent in the STOMP `CONNECT` frame (browsers cannot set headers on a WebSocket handshake). It subscribes to `/topic/orders/{id}`; the server only lets the order's customer, its restaurant's owner or its delivery partner subscribe (`WebSocketAuthInterceptor`). Messages carry only `{orderId, status, previousStatus, at}`, and the page then re-fetches the order over REST, so REST stays the single source of truth. A 20-second poll and automatic reconnect cover dropped connections and changes that publish no message (payment, delivery partner). Clients cannot send messages to the server.
- **Live map:** while an order is `OUT_FOR_DELIVERY`, the rider's page reads the phone's GPS (the browser asks for permission) and sends the position every 5 seconds. The server saves only the latest one and pushes it to `/topic/orders/{id}/rider`; the customer's page moves the pin without loading the order again. If the connection drops, the 20-second poll asks `GET /api/orders/{id}/tracking` instead. An address or restaurant saved without a map position is left off the map.
- **Who sees the rider:** only the customer of that order, only between pick-up and hand-over; then the position is deleted. The restaurant can follow the status but not the rider. For the demo rider this GPS sharing is switched off, because anyone can log in as them.
- **Map pictures** come from OpenStreetMap's public servers, so the customer's browser contacts them, and the credit in the corner of the map must stay. They are free for light use; for real traffic, choose a paid tile provider and change `TILES` in `js/tracking-map.js`.
- **Owner and delivery pages** poll every 10 seconds instead of using WebSockets.
- **First admin:** set `ADMIN_EMAIL` and `ADMIN_PASSWORD` (see `.env.example`) to create one. Owners and delivery partners sign up on `auth.html`; owners' restaurants stay hidden until an admin approves them.

## Design patterns

Each pattern is marked with a `// Design pattern: ...` comment on its class.

| Pattern | Where | Why it fits |
| --- | --- | --- |
| **State** | `com.thali.pattern.state`: `OrderState`, `AbstractOrderState` and one class per status (`PlacedState`, `AcceptedState`, `PreparingState`, `OutForDeliveryState`, `DeliveredState`, `CancelledState`) | An order behaves differently in every status: what can happen next, and who may do it. Each state class owns its own rules, so there are no `if (status == ...)` chains in the services, and a rule change touches one class. |
| **Factory** | `OrderStateFactory`, `DiscountStrategyFactory`, `PartnerAssignmentStrategyFactory`, `AssistantToolFactory` | Each turns a value (an order status, a coupon type, a configuration setting, a tool name) into the matching object. Spring passes in every bean of the family, so a new class is picked up automatically; startup fails if a value has no class or two classes claim it (a tool name made up by the AI model is answered with an error instead). |
| **Observer** | `com.thali.pattern.observer`: `OrderStatusChangedEvent` is published by `OrderStatusService`; `CustomerNotificationObserver`, `RestaurantNotificationObserver` and `DeliveryPartnerNotificationObserver` and `OrderWebSocketObserver` (pushes the change to the browser over WebSocket) listen. `RiderMovedEvent` is published by `RiderTrackingService`; `RiderPositionObserver` pushes it to the customer's map | Changing an order's status should not know who gets told about it. New listeners (email, push, analytics) can be added without touching the ordering code. Observers run only after the transaction commits, so nobody is notified about a change that was rolled back. A second event, `DeliveryAssignedEvent`, tells a delivery partner about an offered delivery. |
| **Strategy** (coupons) | `com.thali.pattern.strategy.discount`: `DiscountStrategy` with `PercentageDiscountStrategy`, `FlatDiscountStrategy`, `FreeDeliveryDiscountStrategy`; chosen by `DiscountStrategyFactory` | Each coupon type is a different way to calculate an amount off. `PriceCalculator` just asks for "the strategy of this coupon's type", so a new coupon type is one new class and one enum value. |
| **Strategy** (delivery partner) | `com.thali.pattern.strategy.assignment`: `PartnerAssignmentStrategy` with `NearestPartnerStrategy` and `LeastBusyPartnerStrategy`; chosen by `PartnerAssignmentStrategyFactory` from the setting `DELIVERY_ASSIGNMENT_STRATEGY` | Two interchangeable rules for "who gets this delivery". Switching is a configuration change, not a code change, and a new rule (say, highest rated) is one new class. |
| **Strategy** (assistant tools) | `com.thali.pattern.strategy.assistant`: `AssistantTool` with `FindDishesTool`, `FindRestaurantsTool`, `GetMenuTool`, `ListOffersTool`, `RecentOrdersTool`; found by `AssistantToolFactory` | The AI model decides at run time which lookup it needs. `AssistantService` runs whichever it names through one interface, so a new ability is one new class. |
| **Builder** | `com.thali.pattern.builder.OrderBuilder`, used by `CheckoutService` | An order is assembled in stages (who and where, the lines copied from the cart, then the price, which depends on those lines) and has about fifteen fields. The builder keeps the steps in one readable chain and refuses to build an order with no lines or no price. |

## Reports

Owners and admins get the same report, differing only in scope: `GET /api/owner/reports` covers the owner's own restaurants, `GET /api/admin/reports` covers every restaurant. Optional query parameters: `restaurantId` (narrow to one restaurant; someone else's id is a 404 for owners), `from` and `to` (ISO dates, both inclusive; default is the last 30 days; at most 366 days).

| Part of the response | What it is |
| --- | --- |
| `revenuePerDay` | Sum of `total_amount` of **delivered** orders per day the order was placed. Every day in the range appears, with 0 when nothing sold, so it can be charted directly. |
| `topDishes` | The 10 dishes with the most portions sold (delivered orders), with their revenue. Ties go to the higher revenue. Dishes are grouped by the name stored on the order line, so a later rename or price change does not split them. |
| `busiestHours` | Orders placed per hour of the day (0-23, server time), busiest first. Counts every order that was not cancelled. |
| `deliveryTime` | Average minutes from order placed to delivered, and from pick-up to delivered, over delivered orders, plus how many deliveries that covers. Null averages mean no deliveries in the period. |

The queries are plain SQL (`GROUP BY`, `SUM`, `AVG`) in `ReportRepository`, filtered by restaurant and a half-open time window so they use the `idx_orders_restaurant_status_created` index. `ReportService` decides which restaurants the caller may see.

## Pricing: the itemized bill

Every price is calculated on the server by one class, `PriceCalculator`, so a quote (`GET /api/cart/quote`) and the final order always agree. The bill has these lines, all rounded half-up to 2 decimals:

```
  subtotal             food at menu prices
- discount             PERCENTAGE or FLAT coupon (0 if none)
= discountedSubtotal
  deliveryFee          the restaurant's fee
- deliveryDiscount     FREE_DELIVERY coupon (0 if none)
= deliveryCharged
  taxableAmount        discountedSubtotal + deliveryCharged
+ gstAmount            taxableAmount x GST rate (5% by default, setting GST_RATE)
= total
```

Worked example: 2 x Paneer (180.00) + 1 x Naan (40.00) = **400.00**, delivery fee 30.00, no coupon: taxable 430.00, GST 21.50, **total 451.50**. With a 10% coupon: discount 40.00, taxable 390.00, GST 19.50, **total 409.50**.

GST is charged on everything the customer pays before tax: the food after discount plus the delivery fee after any waiver. The GST rate used is stored on each order, so changing the setting later never alters past bills.

### Coupons

| Type | Effect |
| --- | --- |
| `PERCENTAGE` | A percent off the food, optionally capped by `maxDiscount` (for example 50% up to 100.00) |
| `FLAT` | A fixed amount off the food, never more than the food costs |
| `FREE_DELIVERY` | The delivery fee is waived (and so is the GST on it); the fee still shows on the bill |

Rules, checked in this order, each with its own message (**409**, code `INVALID_COUPON`): the code exists (case-insensitive) - it is switched on - it has started - it has not expired (the expiry instant itself is still valid) - the food total reaches the **minimum order value** - the **overall usage limit** is not used up - this customer's **per-customer limit** is not used up. Uses are counted from `coupon_redemptions`, ignoring cancelled orders, so cancelling an order gives the use back. At checkout the coupon row is locked, so two customers cannot both take the last use. Admins create coupons with `POST /api/admin/coupons`.

### Offers

An offer is a coupon that an admin chose to advertise, by sending `"publicOffer": true` (or ticking "Show to everyone as an offer" on the admin page). It is off by default, so a private code is never published by accident.

- `GET /api/offers` needs no login and lists only coupons that are public, switched on, inside their dates and not used up. The home page shows them.
- `GET /api/cart/offers` checks each of those against the customer's own cart with the **same rules and the same `PriceCalculator`** as checkout. `saving` is the full bill minus the bill with that coupon (so it includes the GST saved). An offer that does not apply comes back with `usable: false` and a `reason`. The biggest saving comes first.
- "Use offer" on the home page only remembers the code in the browser tab. The server checks it again for the quote and for the order.

## Payments (Razorpay test mode and cash on delivery)

`paymentMethod` at checkout is `CARD`, `UPI` (online, through Razorpay) or `CASH_ON_DELIVERY`.

**Online payment, step by step**

1. **Checkout** (`POST /api/orders`) asks Razorpay to open a payment order for the exact total (in paise: 451.50 becomes 45150) *before* anything is saved. If Razorpay is down the customer gets a `502` and keeps their cart; nothing was created. The order response has a `payment` object with `razorpayOrderId` and `razorpayKeyId`, which is everything the browser needs to open Razorpay Checkout.
2. The customer pays in Razorpay Checkout, which hands the browser `razorpay_order_id`, `razorpay_payment_id` and `razorpay_signature`.
3. The browser sends those to `POST /api/orders/{id}/payment/verify`. The server recomputes the signature (`HMAC-SHA256(order_id + "|" + payment_id, key secret)`) and compares it in constant time. A wrong signature, or a payment that belongs to another order, is a `400` and nothing is marked paid. **The browser saying "I paid" is never trusted.**
4. **The webhook** (`POST /api/payments/razorpay/webhook`) tells the server the same thing from Razorpay's side, so an order is still marked paid if the customer closes the tab right after paying. It has no login (Razorpay has none) and is accepted only with a valid `X-Razorpay-Signature` (`HMAC-SHA256(raw body, webhook secret)`). The body is read as raw bytes, because re-serialising JSON would change the bytes and break the signature.
5. A restaurant cannot **accept** an online order until it is paid (`409`). It can still reject it.

**The webhook is idempotent.** Razorpay delivers events at least once, so duplicates are normal. Two layers make that safe: every event id is stored in `payment_webhook_events` (unique key) in the same transaction as the change, so an event seen before is skipped, even if two copies arrive at the same instant; and every payment change is idempotent in itself (recording an already-recorded payment does nothing), so two different events about one payment, like `payment.captured` and `order.paid`, also have a single effect. Events for unknown orders, unknown types or with the wrong amount are acknowledged with `200` and ignored, because a non-2xx answer makes Razorpay retry for days. A payment for less than the order costs is never marked paid.

| Payment status | Meaning |
| --- | --- |
| `PENDING` | waiting for the customer (online) or for the cash (cash on delivery) |
| `FAILED` | an attempt failed; the customer can retry on the same Razorpay order, and `failureReason` says why |
| `PAID` | money received |
| `REFUNDED` | a paid order was cancelled and the money returned |
| `CANCELLED` | the order was cancelled before anything was paid |

**Refunds.** Cancelling an order (customer cancel or restaurant reject) refunds a paid online order in full, **inside the cancellation's own transaction and before anything else changes**. If Razorpay refuses the refund, the cancellation fails with `502` and the order is left exactly as it was, so an order is never "cancelled but not refunded"; the customer simply tries again. A refund started from the Razorpay dashboard is picked up through the `refund.processed` webhook. If a customer's payment completes after the order was cancelled, it is recorded and refunded at once.

**Cash on delivery** needs no gateway. The payment stays `PENDING` and becomes `PAID` when the delivery partner marks the order delivered.

**Setup (Razorpay test mode, no real money):**

1. Create a free account at razorpay.com and switch the dashboard to **Test Mode**.
2. *Account & Settings -> API keys -> Generate Test Key*. Put the key id and secret in `.env` as `RAZORPAY_KEY_ID` and `RAZORPAY_KEY_SECRET`.
3. For webhooks, Razorpay must reach your machine, so expose it with a tunnel (for example `ngrok http 8080`). *Settings -> Webhooks -> Add*: URL `https://<tunnel-host>/api/payments/razorpay/webhook`, choose a secret and put it in `.env` as `RAZORPAY_WEBHOOK_SECRET`, and tick `payment.captured`, `payment.failed`, `order.paid` and `refund.processed`.
4. Without keys the app still runs: cash on delivery works and card/UPI checkout answers `503`. Keys are only ever read from environment variables, and the secrets never appear in a response or a log line.

**Tests never contact Razorpay.** The code talks to the `PaymentGateway` interface; `RazorpayGateway` (the real HTTP client) is tested against a mock HTTP server, and every integration test swaps in a fake gateway that records what it was asked to do. Signatures in tests are real HMACs computed with test keys, so the actual verification code is exercised.

## Delivery partner assignment

When the kitchen starts preparing, the order is offered to one delivery partner, chosen by the configured strategy among partners who are **on duty** (`PUT /api/delivery/profile` with `available: true` and their position):

| `DELIVERY_ASSIGNMENT_STRATEGY` | Chooses | Ties |
| --- | --- | --- |
| `NEAREST` (default) | the partner closest to the restaurant (Haversine distance from latitude/longitude) | fewer unfinished deliveries, then lower id. A partner with an unknown position counts as infinitely far; if the restaurant has no position, the least busy partner is chosen |
| `LEAST_BUSY` | the partner with the fewest unfinished deliveries (assigned, accepted or picked up) | nearer, then lower id |

The partner then moves through three steps: **accept** (the order stays `PREPARING`), **pick up** (order becomes `OUT_FOR_DELIVERY`; needs accept first) and **deliver** (order becomes `DELIVERED`). If nobody is on duty the order simply stays unassigned, and the restaurant can try again with `POST /api/owner/orders/{id}/assign`, which offers it to someone other than the current partner as long as nobody has accepted. Restaurants can set `latitude` and `longitude` when they are created or edited.

## Order lifecycle

```
PLACED --accept--> ACCEPTED --start preparing--> PREPARING --pick up--> OUT_FOR_DELIVERY --deliver--> DELIVERED
   |                  |
   +--reject (restaurant)--> CANCELLED <--cancel (customer)--+
   +--cancel (customer)------^
```

| From | Action | By | To |
| --- | --- | --- | --- |
| PLACED | accept | restaurant owner | ACCEPTED |
| PLACED | reject | restaurant owner | CANCELLED |
| PLACED, ACCEPTED | cancel | customer | CANCELLED |
| ACCEPTED | start preparing | restaurant owner | PREPARING |
| PREPARING | pick up (after accepting the delivery) | the assigned delivery partner | OUT_FOR_DELIVERY |
| OUT_FOR_DELIVERY | deliver | the assigned delivery partner | DELIVERED |

Everything else is refused: **409** `INVALID_ORDER_TRANSITION` when the order is in the wrong state (the message says what is possible instead), **403** when the action exists but belongs to another role. DELIVERED and CANCELLED are final. Every change writes a row in `order_status_history` (who, from, to, when, note) in the same transaction as the change, and publishes an event for the observers. Two people changing the same order at once is detected (optimistic locking): the second gets **409** `CONCURRENT_MODIFICATION`.

### Checkout

`POST /api/orders` turns the cart into an order in **one database transaction**: order and lines, a pending payment record, the first history row, and emptying the cart all succeed together or not at all. The request contains no amounts. The server reads the current menu prices, copies name and price into each order line, checks the restaurant's minimum order, applies the coupon (if any) and builds the itemized bill with delivery fee and GST (see "Pricing" above). The optional `couponCode` is the only price-related field the client sends; the coupon use is recorded in the same transaction. The cart row is locked during checkout, so a double-click cannot create two orders. Notifications are only logged for now (`LoggingNotificationSender`); email or push can replace it behind the `NotificationSender` interface.
