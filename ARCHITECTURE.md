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

### Production path

```text
Browser → HTTPS edge (planned) → embedded Tomcat on PORT
                                  ├─ GET / → classpath static/index.html → React
                                  ├─ GET /assets/* → versioned Vite assets
                                  └─ GET /api/health → DispatcherServlet → HealthController
Startup → Flyway → PostgreSQL (persistent)
```

The Node build stage runs `npm ci`, typechecking and Vite. The JDK stage copies the result to Spring's static resources and builds the executable JAR using the Maven wrapper. CI runs Java integration tests against PostgreSQL separately. The final JRE image executes the JAR as UID 10001. No Node process, database or credentials ship in the image. The plain development JAR serves only the API.

Restarting the app interrupts requests. An already-open browser keeps its last state until the next check. A check during downtime fails, and a retry succeeds after the server is healthy. A fresh visit requires the server to be available. PostgreSQL retains migration history across container restarts.

### Deployment requirements to verify before going live

No hosting provider or public app URL is configured. These are selection criteria. The local Compose deployment uses HTTP on loopback.

- Use one always-on application instance for the initial simulator, with persistent PostgreSQL, backups, connection limits and storage monitored. Verify availability and budget through **January 31, 2027**. Sleeping compute would interrupt the always-live demo.
- Terminate TLS at the public origin. Forward the original paths and queries for `/`, `/api/*` and later `/ws`. Support HTTPS and WSS upgrades, check idle timeouts against heartbeat intervals and test disconnects through the real proxy.
- Place compute near the database and test the real region with 50 clients before making latency claims. Bound idle connections and check platform connection caps.
- Keep database and future AI credentials in server-side runtime secrets. Verify model availability, rate and token quotas, spending limits and capacity for commentary, moderation and questions. At a planned 2.5 seconds per delivery, allow for 34,560 deliveries per day before counting chat or questions.
