// Companion to verify-feed.mjs. Only run against the disposable local Compose project.
import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { setTimeout as delay } from 'node:timers/promises'

const base = 'http://127.0.0.1:18080/api'
const match = base + '/matches/demo'
const send = (url, body, token) => fetch(url, {
  method: 'POST', headers: { 'Content-Type': 'application/json', ...(token && { Authorization: 'Bearer ' + token }) },
  body: JSON.stringify(body),
})
const fans = await Promise.all(['Test A', 'Test B', 'Test C'].map(async name => {
  const res = await send(base + '/auth/signup', { name, email: randomUUID() + '@example.test', password: randomUUID() })
  assert.equal(res.status, 201)
  return (await res.json()).token
}))
let previous, votes = 0, settlements = 0
const stop = Date.now() + 145000
while (Date.now() < stop) {
  const board = await (await fetch(match + '/leaderboard')).json()
  const target = board.nextPrediction
  settlements = Math.max(settlements, ...board.rankings.map(r => r.settled))
  if (target && previous !== JSON.stringify(target)) {
    previous = JSON.stringify(target)
    await Promise.all(fans.map(async (token, i) => {
      const { gameId, innings, over } = target
      const res = await send(match + '/predictions?gameId=' + gameId, {
        innings, over, bucket: ['0-5', '6-10', '11+'][i],
      }, token)
      if (res.status === 201) votes++
      else assert.equal(res.status, 409)
    }))
    console.log({ target, votes, settlements })
  }
  await delay(800)
}
assert.ok(votes > 0 && settlements > 0)
