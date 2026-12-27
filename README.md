# Krikbuzz Live

Real-time cricket match hub featuring a live-paced **RCB vs MI** (IPL 2025 Match 21, Wankhede) replay over native WebSockets, full scorecard & partnerships, over predictions, fan chat, reactions, and optional AI commentary & Q&A.

![Krikbuzz Live](docs/live.png)

[Mobile View](docs/mobile.png) · [Personal Recap](docs/recap.png) · [Architecture](ARCHITECTURE.md) · [Vercel Guide](VERCEL.md) · [Release Runbook](RELEASE.md)

---

## Features

- **Live Scoreboard & Ball-by-Ball Feed** — Streams deliveries every ~2.5s over native WebSockets (`/ws`) with automatic gap-free catch-up on reconnect and offline scorecard caching via IndexedDB.
- **Full Scorecard & Analytics** — Batting, bowling, partnerships, extras, over summaries, and innings switching without page reloads.
- **Predictions & Leaderboard** — Predict each over, compete for *Beat the Crowd* bonuses, pick your team in *Fan Battle*, and unlock achievement badges.
- **Live Fan Chat & Reactions** — Floating live chat across views, per-delivery emoji reactions, and optional AI moderation.
- **Optional AI Features** — Multi-style AI commentary, innings highlight digests, and *Ask the Match* Q&A (supports Cloudflare Workers AI or Groq; core match & fan features work without an AI key).

---

## Tech Stack

| Layer | Technology |
|---|---|
| **Backend** | Java 21, Spring Boot, Spring Security (JWT + PBKDF2), native WebSockets |
| **Frontend** | React 19, TypeScript, Vite, IndexedDB, Service Worker |
| **Database** | PostgreSQL 17, Flyway migrations (`V1`–`V14`) |
| **Deployment** | Docker Compose (local/VM) or Vercel Container Runtime + Neon + Worker |

---

## Quick Start (Local with Docker)

Requirements: Docker & Docker Compose, OpenSSL.

```sh
# 1. Generate local secrets if .env doesn't exist
test -f .env || (umask 077 && printf 'DB_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env)
grep -q '^JWT_SECRET=' .env || printf 'JWT_SECRET=%s\n' "$(openssl rand -base64 32)" >> .env

# 2. Build and start PostgreSQL + Spring Boot + React
docker compose up --build -d --wait

# 3. Verify health
curl -i http://127.0.0.1:8080/api/health
```

Open **http://127.0.0.1:8080/** in your browser.

```sh
# View logs
docker compose logs -f app

# Stop stack (preserves database volume)
docker compose down
```

---

## Public Deployment (Vercel + Neon + Worker)

The `vercel` Spring profile ([application-vercel.properties](server/src/main/resources/application-vercel.properties)) disables Flyway and the match simulator on web replicas so they scale cleanly:

1. **Database:** Provision a PostgreSQL database (e.g., Neon) and note both the **pooled** and **direct** hostnames.
2. **Vercel Web:** Deploy from the repository root using [vercel.json](vercel.json) (`framework: container`, `fluid: true`, `PORT=8080`, `SPRING_PROFILES_ACTIVE=vercel`) and set `JWT_SECRET`, `DB_URL` (pooled JDBC), `DB_USER`, and `DB_PASSWORD` (see [deploy/web.env.example](deploy/web.env.example)).
3. **Worker:** Run [compose.worker.yaml](compose.worker.yaml) against the **direct** JDBC `DB_URL` (see [deploy/worker.env.example](deploy/worker.env.example)) to apply Flyway migrations and tick the live match.

Full sizing, security, and verification details are in [VERCEL.md](VERCEL.md).

---

## Local Development

Run the backend locally, then start the Vite dev server (which proxies `/api` and `/ws` to `127.0.0.1:8080`):

```sh
cd client
npm ci
npm run dev
```

Run checks:

```sh
# Client typecheck & production build
cd client && npm run build

# Client Playwright suite
cd client && npm test

# Server tests
cd server && ./mvnw test
```

---

## Repository Layout

```text
├── client/                  # React + TypeScript + Vite frontend
├── server/                  # Java 21 Spring Boot API, scoring engine, WebSocket hub & Flyway
├── deploy/                  # Example env files for Vercel web & worker roles
├── docs/                    # Screenshots, design notes & WebSocket benchmark data
├── scripts/                 # Load & feed verification scripts
├── Dockerfile               # Multi-stage build (Node client -> Java 21 JAR)
├── compose.yaml             # Local full-stack Docker Compose (Postgres + App)
├── compose.worker.yaml      # Split-runtime worker Compose for external Postgres
├── compose.production.yaml  # Single-VM production Compose with Caddy TLS
├── vercel.json              # Vercel Container Runtime configuration
├── ARCHITECTURE.md          # System design, scoring rules & WebSocket protocol
├── VERCEL.md                # Split-runtime Vercel + Neon + Worker guide
└── RELEASE.md               # Single-server release runbook
```

---

## Attribution

Match data is derived from [Cricsheet](https://cricsheet.org/downloads/) (IPL 2025 Match 21, RCB vs MI, Wankhede). Team crests are sourced from the [IPL team directory](https://www.iplt20.com/teams). This is an independent demo with no affiliation with the IPL or any team.
