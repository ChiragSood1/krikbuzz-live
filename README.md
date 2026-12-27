# Krikbuzz Live

[Live Match](https://krikbuzz-live-client-roan.vercel.app/) | [Scorecard](https://krikbuzz-live-client-roan.vercel.app/#card) | [Architecture](ARCHITECTURE.md) | [Vercel Guide](VERCEL.md) | [Release Runbook](RELEASE.md) | [AI Usage Log](docs/ai-usage.md)

A mobile-first, real-time cricket match centre built for the **AccioJob India AI Open 2026 (Full Stack Developer — Build)**. It replays **RCB vs Mumbai Indians (IPL 2025 Match 21, Wankhede, 7 April 2025)** ball-by-ball every ~2.5 seconds through a durable Java scoring engine, streaming updates over native WebSockets with gap-free sequence recovery and an offline-capable PWA scorecard.

![Production match view showing RCB vs MI live replay](docs/live.png)

[Phone View](docs/mobile.png) | [Scorecard & Analytics](docs/scorecard.png) | [Predictions](docs/predict.png) | [Personal Recap](docs/recap.png)

---

## Problem Statement

Live cricket apps face four core engineering problems simultaneously:
1. Delivering every ball to concurrent fans in under one second over WebSockets.
2. Recovering every missed delivery in strict sequence order after mobile disconnects with zero duplicates or gaps.
3. Locking over predictions fairly under concurrent traffic so late or duplicate picks are rejected atomically.
4. Running AI commentary, chat moderation, and match Q&A without blocking the live feed, inventing statistics, or exceeding provider quotas.

---

## Core Features

- **Live Scoreboard & Ball-by-Ball Feed:** Native WebSockets (`/ws`) with optional `krikbuzz.score.v1` subprotocol, authoritative snapshots, ping/pong keepalive, and exponential-backoff reconnect with jitter.
- **Offline PWA Scorecard:** Versioned Service Worker (`client/shell.mjs`, `client/src/worker.js`) and transactional IndexedDB checkpoints (`checkpoint.ts`) keep the last confirmed scorecard available offline and generate *While You Were Away* recaps on reconnect.
- **Full Scorecard & Match Analytics:** Batting, bowling, partnerships, extras, over summaries, momentum charts, wicket timeline, and innings switching without page reloads.
- **Over Predictions & Leaderboard:** Pick `0-5`, `6-10`, or `11+` runs for the next over. Atomic row-locked settlement awards `10` points (exact), `3` (adjacent), or `0` (opposite). Includes *Beat the Crowd*, *Fan Battle*, and 7 durable achievement badges.
- **Live Fan Chat & Per-Ball Reactions:** Floating chat across views with `Idempotency-Key` deduplication, rolling `5 attempts / 10s` PostgreSQL rate limiting (`429`), prompt-injection filtering, and fail-closed Groq AI moderation (`422` / `503`). One reaction per user per delivery.
- **Grounded AI Features (Groq):** Non-blocking commentary batches rendered from deterministic templates (plus 5 local client style views), 3-highlight innings summaries, and *Ask the Match* Q&A (text + browser voice input) where the LLM only classifies intents/labels and Java computes every stat from PostgreSQL.
- **Opt-In Web Push Alerts:** VAPID-prepared wicket notifications (`push/WicketAlerts.java`, `WebPush.java`) with endpoint allowlisting (requires `VAPID_*` env vars to activate).

---

## Tech Stack

| Layer | Technology |
| --- | --- |
| **Backend** | Java 21 (virtual threads, records), Spring Boot 4.2.1, Spring Security (HS256 JWT + PBKDF2-HMAC-SHA256), Spring `JdbcClient`, native WebSockets |
| **Frontend** | React 19.3.1, TypeScript, Vite 8.4.5, IndexedDB, Service Worker |
| **Database** | PostgreSQL 17 (local) / Neon Serverless Postgres (prod, `ap-southeast-1`), Flyway (`V1`–`V14`) |
| **AI Provider** | Groq OpenAI-compatible API (`qwen/qwen3.8-27b`, `openai/gpt-oss-120b`, `openai/gpt-oss-20b`) with optional Cloudflare Workers AI adapter |
| **Deployment** | Vercel Container Runtime (`sin1`, `SPRING_PROFILES_ACTIVE=vercel`) + Neon + Docker worker (`compose.worker.yaml`); single-VM (`compose.production.yaml`) and free Render blueprint (`render.yaml`) also included |

---

## System Architecture

```text
Browser (React 19 PWA + IndexedDB + Service Worker)
   ├── GET  /                  ──► Embedded Tomcat (static React bundle)
   ├── REST /api/*             ──► Spring MVC Controllers (stateless Bearer JWT)
   └── WSS  /ws?matchId=demo   ──► MatchHub + FanConnection (virtual thread / socket)
                                        │
        ┌───────────────────────────────┴───────────────────────────────┐
        │   Neon PostgreSQL (ap-southeast-1, Flyway V1–V14)             │
        │   match_streams · games · deliveries · predictions · chat     │
        │   commentary · digests · reactions · feed_versions (triggers) │
        └───────────────────────────────┬───────────────────────────────┘
                                        │
              Private Worker (SPRING_PROFILES_ACTIVE=worker)
              Owns Flyway, 2.5s MatchSimulator, Commentary & Digest
```

- **Split-runtime coordination:** Web replicas on Vercel (`sin1`) use Neon's pooled host (`maximum-pool-size=4`, Flyway/simulator/background-AI disabled). The worker uses Neon's direct host, claims ticks atomically via `UPDATE ... WHERE tick_due <= clock_timestamp()`, and commits deliveries with `SELECT ... FOR UPDATE`.
- **Gap-free WebSocket handoff:** `MatchHub` adds each `FanConnection` (bounded `ArrayBlockingQueue(128)`) to the room *before* reading the database boundary (`store.cursor(id)` for plain clients, `store.snapshot(id)` for `krikbuzz.score.v1`), replays missed balls in 256-row pages, then drains the live queue while suppressing `seq <= sent` and closing on any gap.
- See [ARCHITECTURE.md](ARCHITECTURE.md) for ER diagrams, concurrency details, and the 100,000-user scaling plan.

---

## Database Schema (Flyway `V1`–`V14`)

Flyway metadata is pinned to `public.flyway_schema_history`; all application tables live in the `krikbuzz` schema:

- `V1`: `krikbuzz` schema
- `V2`: `users` (UUID PK, unique normalized email, PBKDF2 hash, `'fan'`/`'admin'` role constraint)
- `V3`: `match_streams` (cursor), `games` (JSONB `Scorecard`), `deliveries` (append-only JSONB `Delivery` with coordinate checks)
- `V4`, `V9`: `predictions` and `locked_votes` view (*Beat the Crowd*)
- `V5`: `chat_rooms`, `chat_messages`, `chat_attempts` (rolling rate limit & idempotency)
- `V6`: `commentary` and `commentary_budget`
- `V7`: `digests` and `digest_budget`
- `V8`: `interactive_budget` (shared UTC caps for moderation & Ask)
- `V10`: `reactions` (unique per user/match/delivery)
- `V11`: `achievements` (7 durable badges)
- `V12`: `support` (RCB/MI locked once per game)
- `V13`: `push_subscriptions`
- `V14`: `match_streams.tick_due` and `feed_versions` counters updated by PostgreSQL triggers

---

## API & WebSocket Contract

All protected endpoints use `Authorization: Bearer <token>`. Permanent match ID is `demo`.

| Method & Path | Description |
| --- | --- |
| `GET /api/health` | `{"status":"ok"}` (`Cache-Control: no-store`) |
| `POST /api/auth/signup` | `{email, password, name}` → `201` `{token, user}` + `HttpOnly` restore cookie (`409` dup, `400` unknown field) |
| `POST /api/auth/login` | `{email, password}` → `200` `{token, user}` (`401` invalid) |
| `POST /api/auth/session` | Custom header `X-Krikbuzz: restore` or `logout` for cookie-backed session refresh |
| `GET /api/matches` · `GET /api/matches/{id}` | Match list or current `MatchSnapshot` (`seq`, `game`, `score`, `nextPrediction`) |
| `GET /api/matches/{id}/balls?since=<seq>` | `{"balls":[...]}` ordered strictly after `since` (256-row keyset pages; `400` if negative) |
| `WSS /ws?matchId={id}&since=<seq>` | Replays missed balls then streams `{"type":"ball","seq":...}`; optional `krikbuzz.score.v1` adds `score` snapshots and side updates |
| `POST /api/matches/{id}/predictions` | Fan only. `{innings, over, bucket}` (`0-5`, `6-10`, `11+`). `409` on duplicate or late pick |
| `GET /api/matches/{id}/leaderboard` | Public rankings and vote counts (private history when authenticated) |
| `GET/POST /api/matches/{id}/chat` | Public history; fan POST `{text}` (optional `Idempotency-Key` UUID) → `201`, `422` blocked, `429` (`Retry-After: 10`), `503` AI unavailable |
| `POST /api/matches/{id}/ask` | `{question}` → `{answer, asOfSeq, gameId, evidence}` (deterministic `Scorebook` output) |
| `GET /api/matches/{id}/commentary` · `/summaries` | AI commentary lines and 3-highlight innings summaries |
| `GET/POST /api/matches/{id}/reactions` | Shared per-ball reactions (1 per fan per ball) |
| `POST /api/matches/{id}/support` · `/achievements` | Fan Battle team lock and badge sync |
| `GET/POST /api/matches/demo/alerts` | VAPID public key and push subscription management |
| `POST /api/matches/{id}/simulate` | Admin only (`ROLE_admin`). Advances one delivery |

---

## AI Grounding & Security

- **Zero hallucinated stats:** In `AskController`, the LLM only returns `{"intent":"<ENUM>"}` from `Question.candidates(text)`. `Question.validate()` checks game state and `Scorebook.answer()` computes all numbers and clickable delivery proofs from PostgreSQL. `Commentary` only selects `ACTION` / `SCORE` / `CONTEXT` labels rendered deterministically by `Commentary.render()`. `Digest` only picks `A` / `B` from precomputed fact pairs.
- **Per-workload Groq quota isolation:** `HostedSettings` supports `GROQ_COMMENTARY_MODEL`, `GROQ_SUMMARY_MODEL`, `GROQ_MODERATION_MODEL`, and `GROQ_QUESTION_MODEL` (defaults to `GROQ_MODEL`). Hosted commentary runs every `15s` in 6-ball batches with bounded 1-retry on HTTP `429`/`5xx`.
- **Auth & validation:** PBKDF2-HMAC-SHA256 (`600,000` iterations, 16-byte salt), dummy-hash timing protection on unknown email, `INSERT ... ON CONFLICT DO NOTHING RETURNING` signup, HS256 JWT with zero clock skew kept in JS memory, `HttpOnly` restore cookie requiring `X-Krikbuzz`, `spring.jackson.deserialization.fail-on-unknown-properties=true` (blocks `"role":"admin"` injection), parameterized `JdbcClient` queries, non-root Docker user `10001`, and `sslmode=verify-full` JDBC TLS.

---

## Quick Start (Local Docker)

Requirements: Docker & Compose v2, OpenSSL.

```sh
git clone https://github.com/ChiragSood1/krikbuzz-live.git
cd krikbuzz-live

if [ ! -e .env ]; then
  (umask 077 && printf 'DB_PASSWORD=%s\nJWT_SECRET=%s\n' "$(openssl rand -hex 24)" "$(openssl rand -base64 32)" > .env)
fi

docker compose up --build -d --wait
curl -fsS http://127.0.0.1:8080/api/health
```

Open `http://127.0.0.1:8080/`. Stop with `docker compose down` (preserves the PostgreSQL volume).

### Environment Variables Reference

Templates: [.env.example](.env.example), [deploy/web.env.example](deploy/web.env.example), [deploy/worker.env.example](deploy/worker.env.example).

| Variable | Purpose |
| --- | --- |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | JDBC URL (`sslmode=verify-full` in prod; pooled Neon host on Vercel, direct host on worker) |
| `JWT_SECRET` | Base64-encoded random key (`>= 32` bytes), identical across web and worker |
| `SPRING_PROFILES_ACTIVE`, `SESSION_SECURE` | `vercel` (`SESSION_SECURE=true`) on Vercel; `worker` on private worker; unset locally |
| `AI_PROVIDER`, `GROQ_API_KEY`, `GROQ_MODEL` | `groq` with fresh server-side key (default `openai/gpt-oss-20b`) |
| `GROQ_COMMENTARY_MODEL`, `GROQ_SUMMARY_MODEL`, `GROQ_MODERATION_MODEL`, `GROQ_QUESTION_MODEL` | Optional per-workload model overrides to isolate Groq daily quotas |
| `COMMENTARY_REQUESTS_PER_DAY`, `SUMMARY_REQUESTS_PER_DAY`, `MODERATION_REQUESTS_PER_DAY`, `QUESTION_REQUESTS_PER_DAY` | Shared PostgreSQL UTC caps (defaults: `50`, `10`, `30`, `10`) |
| `DEMO_ADMIN_EMAIL`, `DEMO_ADMIN_PASSWORD` | Optional admin pair (16–128 char password); leave blank on public demos |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | Optional Web Push keys (`mailto:` subject) |

### Running Tests

```sh
# Backend (87 JUnit/Spring integration tests against PostgreSQL 17)
docker compose up -d --wait db
set -a && . ./.env && set +a
(cd server && ./mvnw -B -ntp clean test)

# Frontend typecheck, strict unused check, production build & audit
(cd client && npm run build && npx tsc --noEmit --noUnusedLocals --noUnusedParameters && npm audit)

# Browser E2E (Playwright) and 50-client WebSocket benchmark
(cd client && BASE_URL=http://127.0.0.1:8080 CHROME_CHANNEL=chrome npm test)
BASE_URL=http://127.0.0.1:8080 node scripts/verify-feed.mjs
```

---

## Verification & Benchmark Results (27 December 2026)

| Run | Rev | Range | Received | Closed | p50 / p95 / p99 (ms) | Worst (ms) | >=1s |
| --- | --- | --- | ---: | ---: | --- | ---: | ---: |
| Local Docker | `6ac0a75` | 154–203 | **2500/2500** | 0 | 12.5 / 21.2 / 51.0 | **51.7 ± 3.3** | 0 |
| Vercel `bom1` | `79d1481` | 1038–1087 | 354/2500 | 50 | 537.1 / 906.7 / 951.4 | 975.3 ± 83.7 | 0 |
| Vercel `sin1` (cold) | `0befeb5` | 1475–1524 | 395/2500 | 50 | 431.1 / 737.0 / 807.9 | 826.5 ± 95.5 | 0 |
| Vercel `sin1` (warm #1) | `0befeb5` | 1783–1832 | **2500/2500** | **0** | **483.8 / 819.3 / 862.0** | **882.6** (±185.6) | **0** |
| Vercel `sin1` (warm #2) | `0befeb5` | 1842–1891 | **2500/2500** | **0** | **492.7 / 812.9 / 846.7** | **871.8** (±194.5) | **0** |
| Vercel `sin1` (50ms poll #1) | `69c2937` | 2004–2053 | 1805/2500 | 46 | 514.1 / 1029.0 / 57130.6 | 68645.8 (±142.6) | 111 |
| Vercel `sin1` (50ms poll #2) | `69c2937` | 2078–2127 | 650/2500 | 50 | 486.2 / 837.3 / 851.4 | 857.2 (±168.4) | 0 |
| Vercel `sin1` (90ms + cursor) | `75a4681` | 2184–2233 | 1728/2500 | 50 | 504.8 / 893.2 / 69509.9 | 77505.7 (±175.5) | 78 |

- **Automated suites:** **87/87** clean Maven tests passed (`0` failures, `0` skipped); **0** `npm audit` vulnerabilities; strict TypeScript unused check clean; `0` secret hits (`gsk_`, `npg_`, `BEGIN PRIVATE KEY`) in Git history.
- **Live Groq verification:** `COMMENTARY` (`qwen/qwen3.8-27b`) reached `96/100 READY, 0 FAILED` (before hitting the daily free-tier cap); `SUMMARY` (`openai/gpt-oss-120b`) produced `Ready` 3-highlight digests for completed innings; `ASK` returned grounded Virat Kohli & Krunal Pandya answers and clean refusals; `CHAT` returned `201` (English & Hinglish), `422` (abuse & prompt injection), and `429` (`Retry-After: 10`).

---

## Known Limitations

- **Hosting & uptime:** The production simulator currently runs on a local Mac Docker worker (`compose.worker.yaml` + `compose.worker-dns.yaml`). Always-on cloud deployment templates are prepared (`deploy/railway.app.json`, `deploy/railway.worker.json`, `render.yaml`) but require external account provisioning.
- **WebSocket stability on Vercel:** While two warm `sin1` runs (`0befeb5`) delivered `5,000/5,000` consecutive balls with `0` disconnects and `worst < 883 ms`, other `sin1` runs (`0befeb5` cold, `69c2937`, `75a4681`) still hit Vercel Container Runtime stalls/disconnects (`1006`). For guaranteed 50-client stability independent of Vercel edge cycling and your Mac, deploy the prepared single-container blueprint (`render.yaml` or `deploy/railway.app.json`) in Singapore.
- **Latency measurement uncertainty:** Warm Vercel `sin1` runs delivered `5,000/5,000` consecutive balls under `883 ms` (`0` >= 1s), though the strict `worst.ms + uncertainty < 1000` assertion in `scripts/verify-feed.mjs` is sensitive to India–Singapore clock-bracket jitter (`±151–195 ms`).
- **Groq free-tier caps:** Each Groq model allows `100 requests/day` on the free tier. Continuous 24/7 commentary at 2.5s/ball (`~34,560` deliveries/day) requires a paid provider tier (`>= 5,760` 6-ball batches/day).
- **Cricket & bonus limits:** Excludes DLS/rain adjustments, super overs, run-outs, and stumpings. Redis pub/sub (`G1`) is omitted in favor of PostgreSQL `feed_versions`. Web Push requires `VAPID_*` keys (currently unset in prod). Real-device Voice Ask requires manual microphone testing.
- **Attribution:** Replay data is derived from [Cricsheet](https://cricsheet.org/downloads/) (IPL match 1473458). Team crests come from the [IPL team directory](https://www.iplt20.com/teams); commercial reuse rights are unverified.
