# Krikbuzz Live architecture

## Phase 0 decisions

- One Java 21 Spring Boot application, with packages by feature. The only feature is `health`. Keeping a single process gives us one deployment unit and a straightforward Java debugging path.
- Spring Boot starts embedded Tomcat and initializes the PostgreSQL connection pool. Flyway checks migration history in `public.flyway_schema_history` and runs pending SQL before startup completes. V1 creates the `krikbuzz` schema. Future migrations should qualify application tables with that schema. Never edit an applied migration.
- PostgreSQL data belongs in the Compose volume locally, and in an external persistent database in production. The database account needs permission to create the schema and migration history. Use a dedicated development database for tests. They start the application and run migrations.
- `GET /api/health` is public liveness. Spring MVC dispatches to `HealthController.health()`. Jackson serializes the Java record and `Cache-Control: no-store` prevents stale checks. A database outage during startup prevents a successful start. An outage later can leave liveness green. Use separate dependency monitoring for readiness.
