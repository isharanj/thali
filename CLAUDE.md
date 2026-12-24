# CLAUDE.md — Thali

Thali is a food delivery web app, built as a portfolio project for a Java software engineer role. Code quality, clear architecture and visible design patterns matter more than feature count.

## Stack

- Java 21, Spring Boot 3, Maven
- MySQL 8, Spring Data JPA, Flyway (migrations)
- Spring Security with JWT
- Tests: JUnit 5, Mockito, Testcontainers (MySQL)
- Frontend: plain HTML/CSS/JavaScript, served by Spring Boot from `src/main/resources/static`. No frontend framework, no build step.

## Architecture rules

- Layered: `controller -> service -> repository`. Controllers never touch repositories; repositories never call services.
- DTOs at the API boundary. Never expose JPA entities in requests or responses. Map entity <-> DTO in a dedicated mapper (or in the service), not in the controller.
- Business logic lives in services, not controllers or entities' getters/setters.
- Validate input with Bean Validation on request DTOs. Handle errors in one `@RestControllerAdvice` returning a consistent error body.
- Package by layer under `com.thali`: `config`, `controller`, `service`, `repository`, `model` (JPA entities), `dto`, `mapper` (entity -> DTO), `exception`, `pattern` (one sub-package per pattern, e.g. `pattern.state`, `pattern.strategy`), plus `security` for JWT code and `payment` for the payment-gateway integration (Razorpay).

## Design patterns

Use these where they genuinely fit, and name them clearly:

- **State** — order lifecycle (PLACED -> ACCEPTED -> PREPARING -> OUT_FOR_DELIVERY -> DELIVERED / CANCELLED).
- **Strategy** — interchangeable algorithms such as delivery fee / discount calculation.
- **Factory** — creating the right strategy or state object.
- **Builder** — constructing complex objects (e.g. order, response/test fixtures).
- **Observer** — reacting to events (e.g. order status changes via Spring `ApplicationEventPublisher`).

For every pattern used:
1. Add a comment on the class naming it, e.g. `// Design pattern: State — ...` with one line on why it fits.
2. Add an entry to the "Design patterns" section of `README.md` (pattern, where it lives, why).

Do not force a pattern where a simple method will do.

## Database

- Every schema or data change goes through a Flyway migration in `src/main/resources/db/migration`, named `V<n>__description.sql`.
- Never edit a migration that has been applied; add a new one.
- Set `spring.jpa.hibernate.ddl-auto=validate` (never `update`/`create`).

## Testing

- Every service has unit tests (JUnit 5 + Mockito, no Spring context).
- Every controller has an integration test (`@SpringBootTest` + MockMvc/TestRestTemplate against a Testcontainers MySQL), including auth cases (401/403) where relevant.
- Run `mvn test` (or `mvn verify`) before declaring a step done, and report failures honestly.

## Security and secrets

- Never commit secrets (DB passwords, JWT secret, API keys). Read them from environment variables, e.g. `${JWT_SECRET}` in `application.yml`.
- Keep a `.env.example` listing every variable with placeholder values; keep `.env` in `.gitignore`.
- Passwords are hashed with BCrypt. JWT secret must come from the environment.

## Working style

- Work in small steps. After each step, explain **what you built and why**, in plain language, for a junior developer: the concept, why this approach, and how the pieces connect. Avoid unexplained jargon.
- Match the surrounding code's style, naming and comment density.
- Keep `README.md` current: setup, running, env vars, design patterns, and API overview.
- Ask before doing anything destructive or outward-facing (deleting files, pushing, publishing).
