// Only for the disposable local split Compose rehearsal. No hosted calls or production data.
import assert from 'node:assert/strict'
import { execFileSync } from 'node:child_process'
import { setTimeout as delay } from 'node:timers/promises'

assert.equal(process.env.COMPOSE_PROJECT_NAME, 'krikbuzz-vercel-test')
const a = 'http://127.0.0.1:18083'
const b = 'http://127.0.0.1:18084'
const match = '/api/matches/demo'
async function call(origin, path, status = 200, body, token) {
  const response = await fetch(origin + path, {
    method: body ? 'POST' : 'GET',
    headers: { 'Content-Type': 'application/json', ...(token && { Authorization: 'Bearer ' + token }) },
    body: JSON.stringify(body), signal: AbortSignal.timeout(6000),
  })
  assert.equal(response.status, status, path + ' returned ' + response.status)
  return status < 300 ? response.json() : null
}
await call(a, '/api/health')
await call(b, '/api/matches')
const credentials = { email: crypto.randomUUID() + '@example.org', password: crypto.randomUUID() }
const {user} = await call(a, '/api/auth/signup', 201, { ...credentials, name: 'Split test' })
const {token} = await call(b, '/api/auth/login', 200, credentials)
await call(a, match + '/simulate', 403, {}, token)
await call(a, match + '/chat')
await call(a, match + '/chat', 503, {text: 'Great shot'}, token)
await call(a, match + '/ask', 503, {question: 'Who is batting?'}, token)
const {seq} = await call(a, match)
const ws = new WebSocket('ws://127.0.0.1:18084/ws?matchId=demo&since=0', 'krikbuzz.score.v1')
const frames = []
ws.onmessage = e => frames.push(JSON.parse(e.data))
async function waitFor(type, check) {
  for (let i = 0; i < 120; i++) {
    if (frames.some(f => f.type === type && check(f))) return
    await delay(100)
  }
  throw Error('Timed out on ' + type)
}
try {
  await waitFor('score', f => f.snapshot.seq >= seq)
  await delay(650)
  let target, current
  for (let i = 0; !target && i < 35; i++) {
    current = await call(a, match)
    target = current.nextPrediction
    if (target?.gameId !== current.game.gameId) target = null
    if (!target) await delay(1000)
  }
  const {gameId, innings, over} = target
  const ball = current.seq
  await call(a, match + '/predictions?gameId=' + gameId, 201, {innings, over, bucket:'6-10'}, token)
  await call(a, match + '/reactions', 200, {game:gameId, seq:ball, kind:3}, token)
  // Fixture for committed moderation and inference results, independent of any real provider.
  const marker = crypto.randomUUID()
  assert.match(user.id, /^[a-f0-9-]{36}$/)
  assert.ok(Number.isSafeInteger(ball))
  execFileSync('docker', ['compose','exec','-T','db','psql','-U','krikbuzz','-v','ON_ERROR_STOP=1'], {
    input: `WITH room AS (
      INSERT INTO krikbuzz.chat_rooms AS r VALUES ('demo',1)
      ON CONFLICT(match_id) DO UPDATE SET last_id=r.last_id+1 RETURNING last_id)
      INSERT INTO krikbuzz.chat_messages(match_id,id,user_id,request_id,message)
      SELECT 'demo',last_id,'${user.id}',gen_random_uuid(),'${marker}' FROM room;
      UPDATE krikbuzz.commentary SET status='READY',line='${marker}' WHERE match_id='demo' AND seq=${ball};`
  })
  await waitFor('chat', f => f.data.text === marker)
  await waitFor('commentary', f => f.data.line === marker)
  await waitFor('reactions', f => f.data.counts.some(c => c.seq === ball && c.kind === 3))
  await waitFor('leaderboard', f => f.data.community.some(c => c.bucket === '6-10' && c.count > 0))
  await waitFor('ball', f => f.seq > ball)
  const {balls} = await call(a, match + '/balls')
  assert.deepEqual(frames.filter(f => f.type === 'ball').map(f => f.seq).slice(0,ball+1),
    balls.slice(0,ball+1).map(f => f.seq))
  console.log('Split rehearsal passed through', ball+1)
} finally { ws.close() }
