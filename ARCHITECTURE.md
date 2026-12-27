# Krikbuzz Live architecture

## Phase 0 decisions

- One Java 21 Spring Boot application, with packages by feature. The first feature was `health`. Keeping a single process gives us one deployment unit and a straightforward Java debugging path.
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

## Phase 1 · Identity and access

### Account creation and login

`AuthController` accepts only the named JSON fields. Unknown fields (including `role`) return 400. The request records strip names and normalize emails using `Locale.ROOT`. Passwords are never trimmed. Validation failures have no credential echo.

`AuthService.signup` runs Spring Security PBKDF2-HMAC-SHA256 (600,000 iterations, random 16-byte salt). `UserRepository.createFan` inserts a row using bound JDBC parameters. PostgreSQL generates a UUID and defaults the role to `fan`. V2 constrains roles and makes the normalized email unique. A single `INSERT … ON CONFLICT DO NOTHING RETURNING` lets one concurrent signup succeed and the other return 409. There is no check-then-insert race.

`AuthService.login` compares the supplied password to the stored hash, doing comparable work against a dummy hash on an unknown email. Either failure returns 401. Only the public user projection leaves the repository for serialization. The opt-in browser restore flow is described below.

### Trust boundary

The server signs one-hour JWTs with a dedicated HS256 key using Spring Security and Nimbus. Claims carry the account UUID, role, issuer and timestamps. There is no password or email in the claims. For protected calls, Spring verifies the signature, issuer and timestamps with mandatory expiry and zero clock skew. Keep server clocks synchronized. A stateless filter chain accepts explicit bearer credentials. Restore and logout use only same-origin custom header POSTs with no cross-origin allowance. Protected business routes never use cookies for authorization.

The simulator matcher requires `ROLE_admin` before MVC dispatch. Missing or invalid credentials give 401, and a valid fan receives 403. An enabled administrator reaches the simulation action in Phase 2. Public GET and HEAD requests remain open. Put any future private reads ahead of that rule.

`DemoAdmin` is off by default. At startup an optional email and password pair inserts an admin or updates an existing admin password. PostgreSQL blocks any collision with a fan. Removing the pair and restarting disables admin login and suppresses admin authority on old tokens. Historical rows remain reserved. Changing the password alone does not revoke tokens. Rotate the signing key to invalidate all sessions immediately. No refresh or per-token revocation service exists in this phase.

### Browser session and return path

`Account` leaves the public view mounted while the native dialog is open. Escape or Close lets the browser return focus to the opening button before React unmounts the dialog. Successful login returns to the same screen with focus on Sign out. When later match actions open the dialog, preserve their context without silently repeating a time-sensitive write.

`authenticate` sends only the fields for the selected operation. A 10-second deadline and cancellation on dismissal prevent a pending response from keeping the form busy. React stores the active token in memory. A path-scoped HttpOnly cookie lets BrowserSession.restore revalidate a fan on refresh. It reads the JWT expiry solely to schedule a guest-state transition. Sign out clears the cookie. Production requires HTTPS. A copied token remains valid on the server until expiry or key rotation. There is no browser-based authority decision.

Implementation references include Spring Security's [password storage](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html), [JWT resource server](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html) and [request authorization](https://docs.spring.io/spring-security/reference/servlet/authorization/authorize-http-requests.html) guides.

## Phase 2 · Cricket scoring

The permanent stream is `demo`. It loops IPL 2025 match 21 with RCB batting first and MI chasing. WankhedeReplay loads a local derivative of Cricsheet match 1473458. Each row identifies the batting side, one-based over and attempt, striker, partner and bowler roster slots, outcome and runs excluding automatic penalties. The twelve participants on each side include the impact substitution. Only eleven bat, and the bowling list follows first appearance. The persisted over and attempt, including wides, determine the next row without an independent in-memory timer cursor. Participant checks guard against scoring drift. The same scoring engine derives the score, target, partnerships and result. Each loop advances the game ID and keeps the stream sequence. At 2.5 seconds per attempt, 253 attempts take roughly 10 minutes 33 seconds.

Older five-over games finish with their original rules before the next game switches to the recording. For those games and separate synthetic test streams, `DeliveryGenerator` picks a plausible attempt using a random source. Its weights increase boundary and dismissal chances late in an innings or when the required rate is high. Lower-order batters take more risks for fewer boundaries. These are heuristics, with no claim of calibration to professional matches. The unseeded live generator and seeded tests use the same logic.

`CricketEngine.play` applies one outcome to immutable records. A wide or no-ball adds a penalty, advances the delivery history and leaves the legal count unchanged. The score uses integer legal balls throughout. Display overs use quotient and remainder by six. Current rate uses six times runs divided by legal balls (zero at the start). Required rate uses runs needed and remaining legal balls, and is absent outside an active chase. Rates round only for display. A single changes ends, as does the sixth legal ball. Two changes cancel. The first attempt in an over locks it even if illegal. Over and innings identifiers start at one.

The team score includes byes and leg-byes. The bowler concedes bat runs, wides and no-ball penalties. A maiden requires six legal balls without a charge to that bowler. Batting balls faced count non-wides, including no-balls. Partnership balls count legal deliveries and partnership runs include all extras. An ordinary wicket belongs to the outgoing partnership. A completed innings never adds a phantom batter. The last pair on its card is historical.

The supported dismissals are bowled, caught and LBW on ordinary legal balls. A no-ball makes the next legal ball a free hit, including across intervening wides. Run-outs, stumpings, caught-fielder identities, compound no-ball plus bye events, overthrows, rain adjustments and super overs are outside this format. Four and six bat runs are boundaries. A winning penalty ends the chase before any additional runs, a winning boundary counts in full and running stops at the target. The second innings opens immediately at the first total plus one as its target. A completed game stays visible until the next delivery opens a new one.

References for scoring decisions include the [MCC Laws, especially 16, 17 and 21–23](https://www.lords.org/getmedia/a4ef9f77-2a25-4f5b-a286-4601f08e6334/Laws-of-Cricket-2017-Code-4th-Edition-%282026%29_5.pdf) and [ICC free-hit conditions](https://www.icc-cricket.com/news/mens-t20i-match-clause-21-no-ball).

### Persistence and replay

- `match_streams` holds a permanent match ID, its last committed sequence and the current game number. An empty stream starts at sequence zero. A game row is created on its first delivery.
- `games` holds one scorecard per (match ID, game number), including the rosters, both innings once opened, individual figures, stands and final result. Its first and last sequence delimit an interval. The active game changes in place and completed games remain available. Player IDs use a team code and fixed squad position. They stay stable across games in this fixed-roster simulation.
- `deliveries` stores one append-only JSON event per (match ID, sequence) with indexed game, innings and over coordinates. A database check keeps the coordinates aligned with the payload. The event identifies the participants before play and the scored innings after play, even when the snapshot has already moved to the chase. `outcome` alone drives deterministic rescoring. Derived fields make a single replay row useful without decoding earlier history.

`MatchStore.append` locks one stream with `SELECT … FOR UPDATE`. A separate statement reads the current game after taking the lock under PostgreSQL READ COMMITTED. This matters when a second writer has waited for a commit. Scoring, card update, delivery insert and cursor advance share one transaction. Failure rolls them all back. No database sequence or history scan assigns delivery numbers. The Spring transaction proxy commits before handing the result to its caller.

A snapshot joins the cursor and active card in one statement. Replay pins the committed upper cursor and reads ordered pages of at most 256 events from the primary key. New arrivals belong to the next request. There is no historical aggregate on the write path. The scorecard and event JSON shapes are persisted contracts. Future schema changes need compatible readers or data migrations.

### Scheduled and admin requests

```text
Spring scheduler → tick() ──────────────────────┐
POST simulate → JWT and admin role → controller ┘
                         ↓
            advance() → MatchStore.append()
                         ↓
            lock stream → load card → ready()
                         ↓
            select outcome → play() → build delivery
                         ↓
            write card + event + cursor → commit
```

One application instance schedules a tick at startup and waits 2.5 seconds after each completion. This avoids a burst after downtime. The next tick resumes from the database, including strike, pending free hit and the current over. Admin requests use the same lock and add independent deliveries. They do not change the timer. A slow database or contention can delay a tick beyond three seconds. Keep one scheduler active until there is explicit coordination between instances. The row lock serializes writers but running two schedulers would increase the pace.

The snapshot points to the first over without an attempt. It can point to the chase opener during the last over of innings one. During the last over of the chase there is no further guaranteed over in that game, so the target is null. After a result it points to the next game's opening over. Phase 2 only exposes this coordinate.

Replay writes JSON progressively without holding a transaction open for the network. An interrupted response should be retried from the last locally applied cursor. Full history still costs bandwidth and database reads proportional to the number of events returned. For a current score, read one snapshot and request only the missing events. Monitor storage growth as each delivery is retained.

## Phase 3 · One ordered stream

```text
Simulator / admin → commit in PostgreSQL
                            ↓
            one shared reader per active match
                            ↓
             shared JSON → bounded fan queues
                            ↓
       replay writer → drain queue → live socket
```

A native client upgrades `/ws?matchId=demo&since=45`. The default stream carries JSON ball frames only. A client negotiating `krikbuzz.score.v1` also gets a typed score snapshot after replay and after each live batch. The snapshot's nested seq identifies the last included ball. It never consumes another sequence number. Additional typed events use the same writer through `publishSideEvent`. They are best effort, have no ball cursor and cannot use reserved types. Invalid stream names and negative or future cursors close with 1008.

**Handoff.** The room starts with a database cursor. Each fan joins its queue *before* reading a consistent snapshot H. One Java 21 virtual thread per socket replays `since < seq <= H` using indexed 256-row pages. Suppose H is 52 and delivery 53 commits while 46 is in flight. The room is already watching. Its dispatcher will enqueue 53 even if the commit occurred between two polls. The writer finishes 52, skips any overlaps at or below 52 and takes 53 from the same queue used for 54 onward. A gap closes the connection. No second sender or mode switch can overtake replay.

**Durability.** A dedicated dispatcher checks the committed cursor about every 90 ms for each active match, then reads one ordered page and a consistent card when it changes. It advances only after offering each event. There is no transient publication to lose. Even a final commit followed by silence is discovered by the next successful poll. A failed read retries from the last offered sequence. The cost is roughly eleven small cursor reads per second for one watched match and up to one polling interval of added latency under normal load. The simulator never waits for network writes. Additional matches share the dispatcher, so a stalled database can delay all rooms.

**Isolation.** Each writer has a 128-frame queue, sends native pings every ten seconds during live service and monitors pong responses. Overflow disconnects that subscriber asynchronously. Peers recover by requesting replay from their last applied cursor. Close, error and writer exit remove subscriptions. The last departing fan retires the room. Long replays retain at most a page plus the queue per writer. Concurrent replay traffic, database contention, socket memory and outbound bandwidth still need capacity planning.

### Browser consistency and recovery

The match mounts one `useMatch` hook. Initial load reads the public snapshot and up to 256 recent deliveries with the existing REST contract. It filters out arrivals above the snapshot cursor and verifies continuity before displaying the pair. It then opens the same-origin native WebSocket using that cursor. The scoreboard requests the optional score protocol so React never has to implement a second cricket engine. The extra score frames cost bandwidth in exchange for authoritative player, chase and partnership figures on every update.

The client keeps two positions.

- The in-memory replay position tracks contiguous delivery frames. Ignore duplicates. On a gap, discard the partial batch, close and retry.
- The applied cursor belongs to a confirmed snapshot. `Replay.seal` checks the server's nested snapshot sequence against the contiguous position. Only this pair may update the display, resume a connection or enter IndexedDB. A late side message cannot move either position.

A single read/write IndexedDB transaction saves the public scorecard, its cursor and the recent balls together. A newer record from another tab wins. No bearer token or user profile enters that store. A fresh visit prefers an authoritative HTTP snapshot. Cached state provides a fallback if the running page loses API access. Storage denial leaves in-memory recovery available. There is no offline application shell in Phase 3.

The socket opens in **Catching up**. Only a matching score frame permits **Live**. A closed or silent connection retries with exponential backoff and jitter. The inactivity watchdog is ten seconds. **Offline** preserves the last confirmed score. Returning online or to the foreground reconnects immediately. Each attempt owns a generation number to discard stale callbacks. HTTP health in the footer is an independent point-in-time diagnostic.

### Rendering

`Match` selects the current innings, orders the two simulated teams and restricts the visible feed to that innings. The scorecard can show the previous innings during a chase. `Recent` opens delivery details, including the attempt number for repeated illegal slots. The feed uses the last 96 confirmed deliveries at most, while both REST and WebSocket replay remain complete. The brand and stitched cricket ball are original SVGs. Inter and Barlow Condensed are bundled locally via Fontsource.

## Phase 4 · Predictions

Both submission and scoring acquire the same PostgreSQL stream row lock and then read a fresh snapshot. The optional gameId query parameter protects our UI against a late submission in a later game with the same innings and over. The required three-field body alone addresses the current target. JWT subject supplies the user. A composite primary key on stream, game, innings, over and fan handles duplicate submissions even if another entry path is added.

A prediction references its stream, user and eventual resolving delivery. Its game number comes exclusively from nextPrediction. A game card does not exist before the first delivery, so an opener can be accepted before that card is inserted. A wide or no-ball counts as an attempt and immediately closes the over to new picks. A synchronous delivery listener settles within the simulation transaction, summing team runs including extras using the over index. A started partial over counts its actual runs. Later unstarted overs in the finished innings are void, without affecting chase picks. Only pending rows can change. A rollback removes the delivery and its scoring together. Retrying cannot increment a second total.

### Standings and live updates

A REPEATABLE READ view calculates standings for the current game. Sort by points, exact picks, earliest participation and UUID in that order. Accuracy divides exact by settled. Pending and void picks count as participation but never end a streak or enter the accuracy denominator. Streaks count consecutive settled picks, ignoring abstentions. Reconstruct the rank just before the latest award from created and resolved delivery coordinates. Omit movement if the participant had no rank then. Rankings reset on the first ball of a new game. Private recent picks retain game numbers across resets.

The stream has an independent board version. Commits mark a watched board dirty. A separate 150 ms worker coalesces bursts, calculates one public table and publishes a leaderboard frame to score-protocol subscribers. HTTP rehydrates private history and rank on reconnect. Public frames contain no private picks. Only the top 50 are broadcast. Reading and sorting the current game's entries costs more as participation grows and is outside the simulator lock. The browser never replays POST requests automatically.

## Fan chat

V5 reserves a rolling slot under a user row lock, then commits before calling the provider. Blocked attempts and failures consume slots. The sixth receives a conservative ten-second retry window. A separate approval transaction increments the room cursor and inserts one message per fan request UUID. That lock orders committed IDs independently of delivery sequences. Only the after-commit listener can publish a chat frame to score-protocol subscribers. The client reads the newest 50, reconciles gaps and reconnects from its last ID, caps memory at 100 messages and renders plain React text.

AiService isolates work by bounded executors with no waiting queue. Six moderation slots have six-second caller deadlines and cancel unfinished work. The Groq adapter enforces a five-second HTTP deadline. The optional native Apple adapter runs a local process without inherited environment secrets. Both require a single boolean field. A safety refusal blocks, and malformed output or an unavailable service fails closed. A small sample cannot establish language coverage or immunity to adversarial messages.

### Reducing feed latency

The first score-protocol run with concurrent prediction writes reached 138.68 ms locally (2,500 deliveries, no errors), above the earlier 112.2 ms ball-only maximum. A committed delivery now also wakes the same serialized dispatcher immediately. One atomic flag coalesces queued wake-ups. This is a hint only. No event payload bypasses PostgreSQL, and the periodic poll still handles missed hints.

## Per-delivery AI

V6 stores a job for each historical delivery and a mandatory synchronous observer adds one per new ball in the scoring transaction. A dedicated timer claims up to six demo deliveries, newest first, using SKIP LOCKED. It commits a 20-second lease and releases the connection before inference. The attempt count fences expired workers. Completion checks the lease generation and publishes a separate commentary event after commit. Three attempts, with five and thirty second backoffs, leave bad output FAILED. Recover abandoned jobs automatically on lease expiry. Following a provider repair an operator can selectively requeue failed ranges by setting status to PENDING, attempts to zero and due to now() for FAILED rows in that range. Inspect backlog with `SELECT match_id,status,count(*) FROM krikbuzz.commentary GROUP BY match_id,status`. There can be another inference after a crash, but only one final line.

The model chooses an approved phrasing for each exact sequence key using the outcome, over, runs, total and chase flag. Java supplies all text and numbers. A missing key or arbitrary string cannot add shots or claims. The immediate score summary is always factual and separate from the AI label. Each subscribed client merges the latest 100 by seq at connect, after a reconnect and once a minute to reconcile missed side events. Only ball frames advance the replay cursor.

## Ask the Match

AskController pins the immutable match snapshot before inference. Question groups related intents so a small model can distinguish an individual from a team or a count from a leader. The server validates one returned label against that subset and checks the original words, player and over count independently. Unknown facts and hypothetical premises produce a refusal. A model output containing prose, extra data or SQL is invalid. No model-controlled text enters a query or an answer.

Scorebook uses fixed parameterized SQL with match, game and an inclusive upper cursor. Append-only deliveries make that view stable even if a new game begins during inference. There is no connection held during inference. Current score, target and partnerships come from the pinned card. Wicket and scoring leaders include ties. Batting comparisons require a ball faced, economy requires a legal ball and compares unrounded fractions. Each over key includes innings. The previous result uses the preceding game's final delivery and its own game ID. Both simulated teams retain their roster as batting order swaps between games. The UI keeps the answer and supporting attempts as of the original sequence while the live feed advances.

The queue uses a delay after each poll. A fixed-rate executor can repeatedly invoke missed ticks after a sleeping machine resumes. The delay bounds request frequency and six slots allow for the eight-second interval plus a slow six-second inference at the normal scoring rate. Old backlog can grow under sustained outages or high manual simulation traffic.

Offline shell uses hashed release assets and normal worker activation. IndexedDB stores the confirmed public state and timestamp atomically. Chrome reopened offline and replayed 132–138. Storage denial preserved live scoring.

Voice uses tap-only browser recognition and editable input. Simulated denial and retry passed in Chrome. Speech may be processed by the browser provider.

Innings summaries use unique jobs per game and innings. Three leased attempts select verified IDs in three groups. The hosted budget defaults to ten calls per UTC day. Six queue tests passed including one-ball chase and invalid response retry.

While away uses a separate visible cursor and groups the captured range by game and innings. Momentum compares successive blocks of six attempts. Added wicket evidence, navigation and last-pick feedback. The packaged suite passed 22 tests after separating voice and answer announcements. A signed-in fan returned across innings at 865–871 and inspected the wicket-free key play.

## Group 2 operational notes

The production build hashes the worker and all shell files. Installation caches only the explicit file list. Navigation to the root reuses the shell. APIs, upgrade requests, bearer requests and writes never receive a cached fallback. The saved score and its applied sequence share one IndexedDB value. A separate seen:demo key tracks visible play for this browser profile. It is shared across tabs. Visibility or reconnect triggers one recap through the first confirmed live score. Older gaps use the REST history. Very long absences can require a large fetch. No missed mutation is submitted automatically.

V7 records only newly completed innings, in the scoring transaction. One worker leases work for 30 seconds, sends choices without credentials or private data and validates one ID in each of finish, impact and rhythm. It saves the three server-rendered facts with evidence only if the attempt still owns the lease. A crash can cause repeat inference. The primary key and conditional write prevent duplicate saved selections. A single-ball chase can legitimately cite the same ball three times. SUMMARY_REQUESTS_PER_DAY caps hosted calls at ten by default. Disabled or exhausted hosted budgets cannot cover continuous production. Clients refresh the latest two innings every 15 seconds while connected.

## Hosted model capacity audit

A 2.5-second cycle produces 34,560 attempts daily. Six per request gives a minimum 5,760 commentary calls. With the current eight-second delay plus inference the ceiling is about 10,800 polls/day. The isolated stream recorded 29 completed innings in 879 attempts, implying roughly 1,140 summaries/day. Add one call per moderation attempt and per eligible question, plus retries. The default hosted limits of 50 commentary calls and 10 summaries are safety caps for development.

Codex counted prompt content and sample compact JSON using o200k_base outside the repo. Three-ball batches averaged 146.56 input and 16 output tokens, six-ball batches 219.13 and 31, over sequences 796–845. Sample moderation, question and summary pairs were 106/5, 91/8 and 105/14. With full batches, 1,000 chat messages and 200 questions, allow 8,100 requests and roughly 1.51M input and 201k visible output tokens daily. These exclude message wrappers, hidden reasoning and retries. Longer sequence keys, different tokenizers, longer questions and less efficient batching increase actual demand. Only provider metering establishes billed usage.

[Groq free limits](https://console.groq.com/docs/rate-limits) list 100 requests/day and 200k tokens/day for GPT-OSS 20B. [Groq list rates](https://console.groq.com/docs/model/openai/gpt-oss-20b) imply about $0.33/day for this illustrative full-batch workload before overhead.

The earlier 1B proxy is withdrawn. [Cloudflare retired it on November 20](https://developers.cloudflare.com/changelog/post/2026-11-05-planned-model-deprecations/). The alternative adapter targets [Gemma 4 26B A4B IT](https://developers.cloudflare.com/workers-ai/models/gemma-4-26b-a4b-it/) via the OpenAI-compatible endpoint. At $0.10/M input and $0.30/M output, the sample workload costs about $0.211/day gross, exceeding the [free allocation](https://developers.cloudflare.com/workers-ai/platform/pricing/) equivalent of $0.11/day. Include the Workers Paid plan cost and check [account limits](https://developers.cloudflare.com/workers-ai/platform/limits/) before choosing. The default text-generation limit is 300 RPM, with 20 RPM on standard billing for paid-only models. Groq developer limits for GPT-OSS 20B are [1,000 RPM and 250K TPM](https://console.groq.com/docs/models). At 8,100 requests/day average traffic is 5.63 RPM, before bursts and retries. Six is a batch maximum. At 10,800 commentary calls the example rises to 13,140 total requests/day. Sample tokenizer counts cannot predict either provider's billed reasoning, template overhead or retry rates. HostedModel records provider-reported token counts only. No text or credentials are logged.

## Group 3 implementation notes

Added opt-in Cloudflare inference, durable interactive quotas and TLS deployment configuration. Verified 75 server tests and local Caddy validation. Hosted quality and costs need staging.

Restored fan JWTs via a scoped HttpOnly Strict cookie and same-origin custom header. Protected actions still require Bearer. Added account and IP throttling and isolated questions per match after a 429 regression. Verified 76 backend tests and browser refresh and logout.

Applied UI UX Pro Max sports typography and accessibility guidance to an original editorial match layout. Checked seven Chrome widths, 22 browser tests and adjusted ball artwork behind narrow scores.

The stream lock freezes entries on the first attempt. Settlement stores the tally and one crowd result per immutable pick. Five voters and a unique wrong plurality are required. Prediction and restart suites passed.

Batched persisted reactions by game every 750 ms and kept their totals separate from delivery cursors. Two Chrome sessions verified fan-out and duplicate rejection. Scoped a previously ambiguous filter test.

Reconciled seven badges from persisted game results on profile sync. Unlock time records first reconciliation. Prediction tests verified repeat sync, points isolation and a completed title.

Derived interactive innings moments from sealed delivery history. Tested a sixth-ball extra, milestone and wicket before over completion.

Added team selection under the game lock. Shared leaderboard snapshots aggregate supporter accuracy across all their game picks. Verified first choice, private selection, rollover and 14 prediction tests.

Preserved shared professional AI lines. Offered four labelled fact templates and a local preference while optional hosted style generation remains disabled for capacity. Tested wide versus boundary wording.

Implemented opt-in encrypted VAPID push with endpoint allowlisting and at-most-once delivery. Verified request preparation and Chrome deep links. Fixed a prediction test selecting team support. Device receipt unverified.

Inspected seven live widths again, protected narrow scores from the artwork and moved social controls below player statistics on phones.

## Data relationships

```mermaid
erDiagram
  MATCH_STREAMS ||--o{ GAMES : cycles
  GAMES ||--o{ DELIVERIES : records
  DELIVERIES ||--|| COMMENTARY : queues
  DELIVERIES ||--o| DIGESTS : closes
  DELIVERIES ||--o{ REACTIONS : receives
  USERS ||--o{ REACTIONS : sends
  USERS ||--o{ PREDICTIONS : submits
  MATCH_STREAMS ||--o{ PREDICTIONS : locks
  USERS ||--o{ SUPPORT : chooses
  USERS ||--o{ ACHIEVEMENTS : earns
  USERS ||--o{ PUSH_SUBSCRIPTIONS : registers
  USERS ||--o{ CHAT_MESSAGES : writes
```

Prediction targets can reference the next game before its first ball. The foreign key therefore uses the stream. Settled rows reference a real delivery. User identifiers and counts can appear on public rankings. Private history, chosen team and badges require the viewer token.

## Failure domains and a proposed 100,000-fan design

```mermaid
flowchart LR
  Browser -->|HTTPS and WSS| Caddy
  Caddy --> Spring
  Spring -->|transactions and replay| PostgreSQL
  PostgreSQL -->|claimed jobs| Workers
  Workers -->|bounded inference| Provider
  Spring -->|after commit| MatchHub
  MatchHub -->|one writer per socket| Browser
  Spring -->|opt in| PushService
```

Workers are in the single JVM. Caddy is in the production override only. Connections have bounded queues. A failed AI request does not hold a JDBC connection while waiting. Monitor database pool waits, open sockets, queue depth, failed jobs, WAL and disk. At 34,560 balls per day the stream adds about a million rows per month plus commentary, chat and indexes. Preserve complete replay. Partition by sequence range and test indexed access to older partitions before moving any data. Avoid logging auth headers, push endpoints and inference payloads.

One 585-byte example at 100,000 sockets every 2.5 seconds uses 23.4 MB/s before snapshots, TLS and side events. Bandwidth, slow writes, copying room membership on churn and reconnect reads are risks. Sample frame sizes, queued bytes, GC pauses and room polling lag. Use a hot tail cache, jittered retries and gateway partitions. Coalesce standings and reaction deltas. Benchmark both synchronized reconnect and steady load.

**Redis is proposed only.** A second app running the current scheduler can double the tick rate. Row locking alone only serializes those ticks. Require database-fenced writer ownership and a persisted next due time, shared request limits, idempotent outbox publication, separate gateways and Redis wakeups backed by PostgreSQL gap recovery. Test identical streams on both nodes, leader termination, Redis loss, chat reconciliation, duplicate push suppression and recovery before enabling. The single-host release retains the tested path.

Documented the tested single-instance release, rollout limits and proposed scaling. Verified local links, both benchmark files, clean clone and passing GitHub Actions for dfbb07c.

Chrome exposed duplicate sections on game rollover. Reproduced two player sections in the controlled test, gave siblings distinct React keys and passed all 28 packaged checks.

Split Spring into a web profile and a private worker. A PostgreSQL tick claim rolls back with its delivery. Tested six contenders, two Docker workers, two web replicas and 50 simultaneous score sockets. Side updates use committed versions for demo.

Added opt-in Workers AI Granite with model allowlisting and request tests. The default model is unchanged. Live provider quality, usage and compatibility still require a private trial.

## Vercel split runtime

See [VERCEL.md](VERCEL.md) for operational limits and exact credentials. The existing Dockerfile produces both roles. Only the private worker runs Flyway, scheduled simulation and background inference. It checks eligibility every 150 ms using the database clock. One conditional row update sets a 2.5-second deadline in the same transaction as scoring, settlements and durable jobs. A competing writer rechecks the deadline after the lock releases. A failed transaction releases its claim. Explicit admin simulation remains separately authorized and serialized.

The public vercel profile uses 0–4 pooled connections per replica. Allow up to four times peak replicas plus five direct connections per worker, migrations and operational headroom. No connection belongs to a WebSocket. An active room polls committed sequence every 90 ms per replica, independently of viewer count. Each subscriber registers before reading a fixed high-water mark, replays through it and drains queued newer deliveries. React retries from a validated snapshot, never from a partial replay. Slow readers have bounded queues and reconnect independently.

For demo, a 500 ms active-room poll watches board version, chat ID and transactional commentary/reaction counters. Changes refresh public data only. These optional events use no ball sequence. HTTP history hydrates reconnects. Polling adds database traffic but avoids session-scoped LISTEN on pooled connections. Additional matches would need independent side cursors. The single-process default retains its existing local event path.

Prepared the root Container configuration and private worker Compose file. Rehearsed worker and web shutdown separately. No hosted deployment or provider calls were made.

Integrated the two approved Concept D references with existing live data and one socket. Used UI UX Pro Max for focus and shared navigation. Verified 82 Java tests, 28 updated browser regressions and responsive checks. No hosted AI trial.

Compared Chrome captures against the approved references and refined spacing, mobile history and chart evidence. AI Key shares the summary query. The final packaged suite passed 31 browser tests. Local socket tests delivered 7500 of 7500 receipts.

Hash navigation switches between Live, Scorecard, Predictions, Leaderboard and Profile. The match subscription and floating chat stay mounted across views so navigation preserves the socket and unsent messages. All 32 packaged Chrome tests passed, including history, draft retention and keyboard controls.

Adapted the Cricsheet fixture and validated all 253 attempts through serialized scorecards. The Maven suite passed 83 tests on the legacy test database.

Integrated the IPL team crests, replay date and T20 charts. All 33 packaged Chrome tests passed. Checked late first innings, chase and final layouts with recorded scorecards at seven widths.
