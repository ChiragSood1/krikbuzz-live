// Node 22+. Use only against an authorized, uninterrupted, automatically ticking demo.
import { setTimeout as delay } from 'node:timers/promises'
import assert from 'node:assert/strict'

const url = new URL('/api/matches/demo', process.env.BASE_URL ?? 'http://127.0.0.1:8080')
const clients = 50
const count = 50
const now = () => performance.timeOrigin + performance.now()
const read = async (suffix = '') => {
  const result = await fetch(url.href + suffix, { signal: AbortSignal.timeout(5000) })
  assert.equal(result.status, 200)
  return result.json()
}
function socket(since, protocol) {
  const ws = new URL('/ws?matchId=demo&since=' + since, url)
  ws.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
  return new WebSocket(ws, protocol)
}

// The server samples its clock inside the request/response interval. Bound the
// offset by bracketing this sample, using the tightest of five round trips.
async function clock() {
  const samples = []
  for (let i = 0; i < 5; i++) {
    const { seq } = await read()
    const start = now()
    const ws = socket(seq, 'krikbuzz.score.v1')
    try {
      samples.push(await new Promise((resolve, reject) => {
        const timeout = setTimeout(() => reject(Error('Clock probe timed out')), 5000)
        ws.onmessage = ({ data }) => {
          const end = now()
          const frame = JSON.parse(data)
          if (frame.type !== 'score') return
          clearTimeout(timeout)
          resolve({ offset: Date.parse(frame.serverTime) - (start + end) / 2, error: (end - start) / 2 + 1 })
        }
      }))
    } finally { ws.close() }
  }
  return samples.sort((a, b) => a.error - b.error)[0]
}

const before = await clock()
const { seq } = await read()
const score = process.env.SCORE_PROTOCOL === '1'
const sideEvents = {}
const fans = Array.from({ length: clients }, () => ({
  ws: socket(seq, score ? 'krikbuzz.score.v1' : undefined), rows: [], closed: false,
}))
try {
  await Promise.all(fans.map(fan => new Promise((resolve, reject) => {
    const timeout = setTimeout(() => reject(Error('Handshake timed out')), 10000)
    fan.ws.onopen = () => { clearTimeout(timeout); resolve() }
    fan.ws.onerror = () => reject(Error('WebSocket failed'))
    fan.ws.onclose = () => { fan.closed = true }
    fan.ws.onmessage = ({ data }) => {
      const at = now()
      const event = JSON.parse(data)
      if (event.type !== 'ball') {
        assert.ok(score && !('seq' in event))
        sideEvents[event.type] = (sideEvents[event.type] ?? 0) + 1
      } else {
        assert.equal(event.matchId, 'demo')
        assert.ok(Number.isSafeInteger(event.seq))
        fan.rows.push({ seq: event.seq, at, createdAt: event.createdAt, bytes: Buffer.byteLength(data) })
      }
    }
  })))
  // Exclude everything committed before all handshakes completed.
  const start = (await read()).seq
  const end = start + count
  console.log('Connected', clients, 'measuring live range', start + 1, 'through', end)
  const deadline = now() + 175000
  while (now() < deadline && fans.some(f => (f.rows.at(-1)?.seq ?? 0) <= end)) {
    await delay(100)
  }
  const { balls } = await read('/balls?since=' + start)
  const truth = balls.slice(0, count)
  assert.deepEqual(truth.map(b => b.seq), Array.from({ length: count }, (_, i) => start + i + 1))
  const after = await clock()
  const offset = (before.offset + after.offset) / 2
  const uncertainty = Math.max(before.error, after.error) + Math.abs(before.offset - after.offset) / 2 + 1
  const times = []
  const gaps = []
  let missing = 0, duplicates = 0, outOfOrder = 0, worst
  for (const [index, fan] of fans.entries()) {
    const seen = new Set()
    let high = start
    let last
    for (const row of fan.rows.filter(d => d.seq > start && d.seq <= end)) {
      if (seen.has(row.seq)) duplicates++
      if (row.seq < high) outOfOrder++
      if (last) gaps.push(row.at - last)
      last = row.at
      high = Math.max(high, row.seq)
      seen.add(row.seq)
      assert.equal(row.createdAt, truth[row.seq - start - 1].createdAt)
      const latency = row.at + offset - Date.parse(row.createdAt)
      times.push(latency)
      if (!worst || latency > worst.ms) worst = { client: index + 1, seq: row.seq, ms: latency }
    }
    missing += truth.filter(b => !seen.has(b.seq)).length
  }
  times.sort((a, b) => a - b)
  const percentile = p => times[Math.ceil(times.length * p) - 1]
  const closed = fans.filter(f => f.closed).length
  const report = {
    origin: url.origin, score, sideEvents, clients, count, start: start + 1, end, received: times.length,
    missing, duplicates, outOfOrder, closed, before, after, offset, uncertainty,
    p50: percentile(.5), p95: percentile(.95), p99: percentile(.99), worst,
    atLeast1000ms: times.filter(t => t >= 1000).length, maxReceiptGapMs: Math.max(...gaps),
    maxGenerationGapMs: Math.max(...truth.slice(1).map((b, i) =>
      Date.parse(b.createdAt) - Date.parse(truth[i].createdAt))),
    maxBallBytes: Math.max(...fans[0].rows.map(r => r.bytes)),
  }
  console.log(JSON.stringify(report, null, 2))
  assert.equal(missing + duplicates + outOfOrder + closed, 0)
  assert.equal(times.length, clients * count)
  assert.ok(times[0] >= -uncertainty && worst.ms + uncertainty < 1000)
} finally {
  fans.forEach(f => f.ws.close())
}
