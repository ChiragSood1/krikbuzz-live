# Krikbuzz Live architecture

## What runs where

```mermaid
flowchart LR
    Fan["React SPA · service worker · IndexedDB"] <-->|HTTPS and WSS| Web["Vercel · Spring Boot web replicas"]
    Web <-->|"REST, committed feed and versions"| DB[("Neon PostgreSQL")]
    Worker["Private Docker worker · Mac"] -->|"Flyway, tick claim and scoring"| DB
    Worker <-->|"Job leases and results"| DB
    Web -.->|"Ask and moderation when configured"| Model["Hosted LLM"]
    Worker -.->|"Commentary and digests when configured"| Model
    Worker -.->|"Wicket alerts with VAPID"| Push["Browser push service"]
```

The [public site](https://krikbuzz-live-client-roan.vercel.app/) serves the SPA and API together. The same [Dockerfile](Dockerfile) produces the two roles. In the `vercel` profile Spring serves requests and sockets with a pool of up to four connections per replica. It disables scheduled simulation, migrations and background inference. The `worker` profile connects directly to Neon, applies Flyway, runs the clock and processes configured jobs. Its HTTP listener is local to its container. Neither role needs a database connection per socket. The dashed services were unavailable during the production audit.

A single local Compose app combines both roles and uses the bundled PostgreSQL service. Flyway history stays in `public` while application tables use the explicit `krikbuzz` schema. This prevents the default search path from changing migration history resolution when a schema matching the database user appears.

**Failure boundary.** A web replica can serve the last committed score and return a healthy liveness response while the private writer is down. Check two snapshots several seconds apart and the last delivery timestamp. The worker host's default DNS refused the Neon hostname on 27 December. A worker-only [DNS override](compose.worker-dns.yaml) restored resolution without disabling TLS verification. Host sleep, connection loss and database limits still interrupt scoring. No uptime guarantee follows from this setup.

## Code map

Java packages below are relative to [server/src/main/java/in/krikbuzz](server/src/main/java/in/krikbuzz). Browser modules are under [client/src](client/src). The SPA uses hash navigation. One `useMatch` instance owns the socket across views and chat stays mounted independently. See the [audited results](README.md#verification) before interpreting any local test as a production guarantee.

## Identity and access

### Account creation and login

`AuthController` accepts only the named JSON fields. Unknown fields (including `role`) return 400. The request records strip names and normalize emails using `Locale.ROOT`. Passwords are never trimmed. Validation failures have no credential echo.

`AuthService.signup` runs Spring Security PBKDF2-HMAC-SHA256 (600,000 iterations, random 16-byte salt). `UserRepository.createFan` inserts a row using bound JDBC parameters. PostgreSQL generates a UUID and defaults the role to `fan`. V2 constrains roles and makes the normalized email unique. A single `INSERT … ON CONFLICT DO NOTHING RETURNING` lets one concurrent signup succeed and the other return 409. There is no check-then-insert race.

`AuthService.login` compares the supplied password to the stored hash, doing comparable work against a dummy hash on an unknown email. Either failure returns 401. Only the public user projection leaves the repository for serialization. The opt-in browser restore flow is described below.

### Trust boundary

The server signs one-hour JWTs with a dedicated HS256 key using Spring Security and Nimbus. Claims carry the account UUID, role, issuer and timestamps. There is no password or email in the claims. For protected calls, Spring verifies the signature, issuer and timestamps with mandatory expiry and zero clock skew. Keep server clocks synchronized. A stateless filter chain accepts explicit bearer credentials. Restore and logout use only same-origin custom header POSTs with no cross-origin allowance. Protected business routes never use cookies for authorization.

The simulator matcher requires `ROLE_admin` before MVC dispatch. Missing or invalid credentials give 401, and a valid fan receives 403. The authenticated administrator path is covered by AuthContractTest. Public GET and HEAD requests remain open. Put any future private reads ahead of that rule.

`DemoAdmin` is off by default. At startup an optional email and password pair inserts an admin or updates an existing admin password. PostgreSQL blocks any collision with a fan. Removing the pair and restarting disables admin login and suppresses admin authority on old tokens. Historical rows remain reserved. Changing the password alone does not revoke tokens. Rotate the signing key to invalidate all sessions immediately. There is no refresh or per-token revocation service.

### Browser sessions

Fan sign-in keeps the bearer in memory. A path-scoped HttpOnly SameSite Strict cookie allows restoration through a custom-header POST. The browser clears the cookie on sign-out. JWT expiry still applies and individual issued tokens are not centrally revoked. Admin access is memory-only. Login throttling is per process, while chat attempts are counted in PostgreSQL.

## Cricket scoring

The permanent stream is `demo`. It loops IPL 2025 match 21 with RCB batting first and MI chasing. WankhedeReplay loads a local derivative of Cricsheet match 1473458. Each row identifies the batting side, one-based over and attempt, striker, partner and bowler roster slots, outcome and runs excluding automatic penalties. The twelve participants on each side include the impact substitution. Only eleven bat, and the bowling list follows first appearance. The persisted over and attempt, including wides, determine the next row without an independent in-memory timer cursor. Participant checks guard against scoring drift. The same scoring engine derives the score, target, partnerships and result. Each loop advances the game ID and keeps the stream sequence. At 2.5 seconds per attempt, 253 attempts take roughly 10 minutes 33 seconds.

Older five-over games finish with their original rules before the next game switches to the recording. For those games and separate synthetic test streams, `DeliveryGenerator` picks a plausible attempt using a random source. Its weights increase boundary and dismissal chances late in an innings or when the required rate is high. Lower-order batters take more risks for fewer boundaries. These are heuristics, with no claim of calibration to professional matches. The generated format remains available for isolated test streams.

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

### Two paths to a delivery

The worker checks every 150 ms after the previous poll finishes. `MatchStore.appendIfDue` uses an UPDATE on the stream with a due-time predicate. The winner holds the row lock, moves the deadline 2.5 seconds forward and reads a fresh snapshot. A rollback releases the claim. The admin endpoint calls `append` directly, acquiring the same lock without changing the scheduled deadline. A missed deadline does not produce a burst of retroactive balls.

`appendLocked` persists the card with a cursor guard, then a data-modifying CTE inserts the delivery, enqueues commentary and advances the stream in one trip. Synchronous prediction settlement and innings job creation participate in that transaction. No AI call or socket send runs under the stream lock. Inter-region round trips still add to the interval between generation and receipt.

## One ordered stream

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

**Durability.** Every 90 ms after a poll, the dispatcher queries each active room for a newer cursor, card and last delivery together. A jump larger than one triggers ordered pagination through that committed cursor. It advances only after offering each event. There is no transient publication to lose. Even a final commit followed by silence is discovered by the next successful poll. A failed read retries from the last offered sequence. The cost is roughly eleven small cursor reads per second for one watched match and up to one polling interval of added latency under normal load. The simulator never waits for network writes. Additional matches share the dispatcher, so a stalled database can delay all rooms.

**Isolation.** Each writer has a 128-frame queue, sends native pings every ten seconds during live service and monitors pong responses. Overflow disconnects that subscriber asynchronously. Peers recover by requesting replay from their last applied cursor. Close, error and writer exit remove subscriptions. The last departing fan retires the room. Long replays retain at most a page plus the queue per writer. Concurrent replay traffic, database contention, socket memory and outbound bandwidth still need capacity planning.

### Browser consistency and recovery

The match mounts one `useMatch` hook. Initial load reads the public snapshot and up to 256 recent deliveries with the existing REST contract. It filters out arrivals above the snapshot cursor and verifies continuity before displaying the pair. It then opens the same-origin native WebSocket using that cursor. The scoreboard requests the optional score protocol so React never has to implement a second cricket engine. The extra score frames cost bandwidth in exchange for authoritative player, chase and partnership figures on every update.

The client keeps two positions.

- The in-memory replay position tracks contiguous delivery frames. Ignore duplicates. On a gap, discard the partial batch, close and retry.
- The applied cursor belongs to a confirmed snapshot. `Replay.seal` checks the server's nested snapshot sequence against the contiguous position. Only this pair may update the display, resume a connection or enter IndexedDB. A late side message cannot move either position.

A single read/write IndexedDB transaction saves the public scorecard, its cursor and the recent balls together. A newer record from another tab wins. No bearer token or user profile enters that store. A fresh visit prefers an authoritative HTTP snapshot. Cached state provides a fallback if the running page loses API access. Storage denial leaves in-memory recovery available. There is no offline application shell in Phase 3.

The socket opens in **Catching up**. Only a matching score frame permits **Live**. A closed or silent connection retries with exponential backoff and jitter. The inactivity watchdog is ten seconds. **Offline** preserves the last confirmed score. Returning online or to the foreground reconnects immediately. Each attempt owns a generation number to discard stale callbacks. HTTP health in the footer is an independent point-in-time diagnostic.

### Offline recovery

A versioned service worker caches the shell and hashed assets. The public card and last 256 attempts live in IndexedDB. The separate last-seen marker identifies the fan’s recap boundary. If the first socket never opened, a visible saved card supplies the initial boundary. The recap falls back to the REST history endpoint for longer gaps. A cold offline reopen needs an earlier successful online load. Authenticated responses never enter the shell cache.

## Predictions

Both submission and scoring acquire the same PostgreSQL stream row lock and then read a fresh snapshot. The optional gameId query parameter protects our UI against a late submission in a later game with the same innings and over. The required three-field body alone addresses the current target. JWT subject supplies the user. A composite primary key on stream, game, innings, over and fan handles duplicate submissions even if another entry path is added.

A prediction references its stream, user and eventual resolving delivery. Its game number comes exclusively from nextPrediction. A game card does not exist before the first delivery, so an opener can be accepted before that card is inserted. A wide or no-ball counts as an attempt and immediately closes the over to new picks. A synchronous delivery listener settles within the simulation transaction, summing team runs including extras using the over index. A started partial over counts its actual runs. Later unstarted overs in the finished innings are void, without affecting chase picks. Only pending rows can change. A rollback removes the delivery and its scoring together. Retrying cannot increment a second total.

### Standings and live updates

A REPEATABLE READ view calculates standings for the current game. Sort by points, exact picks, earliest participation and UUID in that order. Accuracy divides exact by settled. Pending and void picks count as participation but never end a streak or enter the accuracy denominator. Streaks count consecutive settled picks, ignoring abstentions. Reconstruct the rank just before the latest award from created and resolved delivery coordinates. Omit movement if the participant had no rank then. Rankings reset on the first ball of a new game. Private recent picks retain game numbers across resets.

The stream has an independent board version. Commits mark a watched board dirty. In local combined mode a separate 150 ms worker coalesces bursts, calculates one public table and publishes a leaderboard frame to score-protocol subscribers. HTTP rehydrates private history and rank on reconnect. Public frames contain no private picks. Only the top 50 are broadcast. Reading and sorting the current game's entries costs more as participation grows and is outside the simulator lock. The browser never replays POST requests automatically.

## Fan chat

V5 reserves a rolling slot under a user row lock, then commits before calling the provider. Blocked attempts and failures consume slots. The sixth receives a conservative ten-second retry window. A separate approval transaction increments the room cursor and inserts one message per fan request UUID. That lock orders committed IDs independently of delivery sequences. Only the after-commit listener can publish a chat frame to score-protocol subscribers. The client reads the newest 50, reconciles gaps and reconnects from its last ID, caps memory at 100 messages and renders plain React text.

AiService isolates work by bounded executors with no waiting queue. Six moderation slots have six-second caller deadlines and cancel unfinished work. The Groq adapter enforces a five-second HTTP deadline. The optional native Apple adapter runs a local process without inherited environment secrets. Both require a single boolean field. A safety refusal blocks, and malformed output or an unavailable service fails closed. A small sample cannot establish language coverage or immunity to adversarial messages.

## Per-delivery AI

V6 stores a job for each historical delivery and the scoring SQL adds one per new ball. A dedicated timer claims up to six demo deliveries, newest first, using SKIP LOCKED. It commits a 20-second lease and releases the connection before inference. The attempt count fences expired workers. Completion checks the lease generation and publishes a separate commentary event after commit. Three attempts, with five and thirty second backoffs, leave bad output FAILED. Recover abandoned jobs automatically on lease expiry. Following a provider repair an operator can selectively requeue failed ranges by setting status to PENDING, attempts to zero and due to now() for FAILED rows in that range. Inspect backlog with `SELECT match_id,status,count(*) FROM krikbuzz.commentary GROUP BY match_id,status`. There can be another inference after a crash, but only one final line.

The model chooses an approved phrasing for each exact sequence key using the outcome, over, runs, total and chase flag. Java supplies all text and numbers. A missing key or arbitrary string cannot add shots or claims. The immediate score summary is always factual and separate from the AI label. Each subscribed client merges the latest 100 by seq at connect, after a reconnect and once a minute to reconcile missed side events. Only ball frames advance the replay cursor.

## Ask the Match

AskController pins the immutable match snapshot before inference. Question groups related intents so a small model can distinguish an individual from a team or a count from a leader. The server validates one returned label against that subset and checks the original words, player and over count independently. Unknown facts and hypothetical premises produce a refusal. A model output containing prose, extra data or SQL is invalid. No model-controlled text enters a query or an answer.

Scorebook uses fixed parameterized SQL with match, game and an inclusive upper cursor. Append-only deliveries make that view stable even if a new game begins during inference. There is no connection held during inference. Current score, target and partnerships come from the pinned card. Wicket and scoring leaders include ties. Batting comparisons require a ball faced, economy requires a legal ball and compares unrounded fractions. Each over key includes innings. The previous result uses the preceding game's final delivery and its own game ID. Both simulated teams retain their roster as batting order swaps between games. The UI keeps the answer and supporting attempts as of the original sequence while the live feed advances.

### Three highlights and interactive guardrails

`Digest` persists one job per completed innings. The model selects from candidate events for finish, impact and rhythm. Each displayed fact contains a stored ball. A unique job, leases, a daily budget and a three-attempt limit bound retries. The voice control transcribes into an editable field and uses the same question endpoint. The browser may process audio remotely.

`AiService` maintains independent bounded executors. It checks for a configured hosted key before reserving the database budget. A missing key, timeout or invalid classification prevents chat publication. Deterministic ball summaries remain available while AI lines are pending. The defaults are demonstration limits, insufficient for continuous coverage. At 2.5 seconds per ball, even perfect batches of six require 5,760 calls per day before retries, digests, moderation or questions.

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
  USERS ||--o{ CHAT_ATTEMPTS : reserves
  MATCH_STREAMS ||--o| CHAT_ROOMS : hosts
  CHAT_ROOMS ||--o{ CHAT_MESSAGES : orders
  MATCH_STREAMS ||--o| FEED_VERSIONS : invalidates
```

Prediction targets can reference the next game before its first ball. The foreign key therefore uses the stream. Settled rows reference a real delivery. User identifiers and counts can appear on public rankings. Private history, chosen team and badges require the viewer token.

## Deployment and fan-out

The public vercel profile uses 0–4 pooled connections per replica. Allow up to four times peak replicas plus five direct connections per worker, migrations and operational headroom. No connection belongs to a WebSocket. An active room polls committed sequence every 90 ms per replica, independently of viewer count. Each subscriber registers before reading a fixed high-water mark, replays through it and drains queued newer deliveries. React retries from a validated snapshot, never from a partial replay. Slow readers have bounded queues and reconnect independently.

For demo, a 500 ms active-room poll watches board version, chat ID and transactional commentary/reaction counters. Changes refresh public data only. These optional events use no ball sequence. HTTP history hydrates reconnects. Polling adds database traffic but avoids session-scoped LISTEN on pooled connections. Additional matches would need independent side cursors. The single-process default retains its existing local event path.

## Scaling to 100,000 concurrent fans

This is a capacity design, not a load-test result. At 587 bytes per ball and a 2.5-second interval, the payload alone averages 23.48 MB/s across 100,000 viewers. The optional score snapshot, TLS, chat and reconnect traffic add more. A simultaneous reconnect can exhaust the database pool even before sustained writes saturate network egress.

1. Keep PostgreSQL authoritative. Partition streams by match and retain a fenced writer per stream. Commit an outbox entry with each delivery before relaying to regional gateways.
2. Use Redis Pub/Sub for low-latency notification. Resume from a durable log or indexed SQL on a gap. Ephemeral publication alone cannot recover a missed wicket.
3. Partition spectators across socket gateways. Share serialized frames and a small replay window within each gateway. Coalesce identical replay reads, stagger reconnects and bound per-socket queues. A slow consumer reconnects from its last applied cursor.
4. Move process-local abuse limits to shared storage. Cache public standings, keep private history separate and pool database connections across gateways. Partition old deliveries with an indexed archive that preserves the since contract.
5. Before claiming scale, test 100,000 sockets with a slow cohort, simultaneous reconnects, failover and side-event traffic. Monitor p99 and worst receipt latency, commit-to-publish lag, queue saturation, lost connections and pool waits. Redis is not installed here.
