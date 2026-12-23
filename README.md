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

## Run the development client

With the API on port 8080, use Node 22.12+ and npm in a second terminal from the root.

```sh
cd client
npm ci
npm run build
npm run dev -- --host 127.0.0.1 --strictPort
```

Open http://127.0.0.1:5173. In another terminal from `client/`, run `npx playwright install chromium` once, then `BASE_URL=http://127.0.0.1:5173 npm test`. With Chrome installed you can skip the browser download and set `CHROME_CHANNEL=chrome` for the test command.

## AI usage log

| Task | Tool and decision | Agent verification | Limit |
| --- | --- | --- | --- |
| API foundation | Codex generated Spring MVC, Flyway and Compose setup. Used real HTTP and PostgreSQL tests over mocked controllers. | Java 21, clean PostgreSQL 17.12, Maven verify passed 5 tests. | Local only. Health reports HTTP reachability. No entrant-run checks recorded. |
| Restart bug | Codex reproduced a failed second boot and pinned Flyway history to `public`. | 6 Java tests passed, including a second migration pass. Relaunching the JAR returned 200. One V1 entry remained. | Local Compose volume. |
| Connectivity screen | Codex generated the React client and Playwright checks. Used a manual retry and bounded fetch. | Strict typecheck, Vite build and 5 checks passed in Chrome against Vite and Spring. | Failure, HTML and timeout responses injected in browser tests. Success and retry use the actual API. |
