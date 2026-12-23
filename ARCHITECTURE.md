# Krikbuzz Live architecture

## Phase 0 decisions

- One Java 21 Spring Boot application, with packages by feature. The only feature is `health`. Keeping a single process gives us one deployment unit and a straightforward Java debugging path.
- Spring Boot starts embedded Tomcat and initializes the PostgreSQL connection pool. Flyway checks migration history in `public.flyway_schema_history` and runs pending SQL before startup completes. V1 creates the `krikbuzz` schema. Future migrations should qualify application tables with that schema. Never edit an applied migration.
- PostgreSQL data belongs in the Compose volume locally, and in an external persistent database in production. The database account needs permission to create the schema and migration history. Use a dedicated development database for tests. They start the application and run migrations.
- `GET /api/health` is public liveness. Spring MVC dispatches to `HealthController.health()`. Jackson serializes the Java record and `Cache-Control: no-store` prevents stale checks. A database outage during startup prevents a successful start. An outage later can leave liveness green. Use separate dependency monitoring for readiness.

### Why pin Flyway to public?

The default PostgreSQL search path starts with `"$user"`. On an empty database the first matching schema is `public`. Once V1 creates `krikbuzz`, that schema matches the local username and becomes the first choice on new connections. A second boot tried to initialize an independent migration history and failed with “schema already exists”. Setting `spring.flyway.default-schema=public` keeps history in one location on every boot. The regression test loads a new Flyway instance and checks it applies zero migrations.

### Browser request

React mounts `App` at `/`. Its effect calls `checkHealth` with a five-second abort deadline. It requires a successful HTTP response, JSON content type and an object with `status: "ok"`. The polite status region reports the last check. Retry starts another request. No continuous polling or match subscription runs in Phase 0.

Development uses Vite's proxy for `/api` and the reserved `/ws` path. The client always fetches a relative URL. Both development and production omit a catch-all navigation fallback so missing endpoints cannot masquerade as a successful page load.
