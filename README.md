# Krikbuzz Live

India AI Open 2026 · Full Stack Developer · Build

## Run the API locally

Use Docker with Compose v2 or newer and Java 21. From the repository root in a POSIX shell, generate a local database password once. Keep the same password when reusing the volume.

```sh
test -f .env || (umask 077 && printf 'DB_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env)
docker compose up -d --wait db
set -a; . ./.env; set +a
cd server
./mvnw clean verify
./mvnw spring-boot:run
```

From a second terminal run `curl -i http://127.0.0.1:8080/api/health`. Expect HTTP 200 and exactly `{"status":"ok"}`. Stop Java with Ctrl+C. From the repository root, `docker compose down` preserves the database.

## AI usage log

| Task | Tool and decision | Agent verification | Limit |
| --- | --- | --- | --- |
| API foundation | Codex generated Spring MVC, Flyway and Compose setup. Used real HTTP and PostgreSQL tests over mocked controllers. | Java 21, clean PostgreSQL 17.12, Maven verify passed 5 tests. | Local only. Health reports HTTP reachability. No entrant-run checks recorded. |
| Restart bug | Codex reproduced a failed second boot and pinned Flyway history to `public`. | 6 Java tests passed, including a second migration pass. Relaunching the JAR returned 200. One V1 entry remained. | Local Compose volume. |
