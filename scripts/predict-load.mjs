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
let game, last, reactions=0, supporters=0
let previous, votes = 0, settlements = 0
const stop = Date.now() + 145000
while (Date.now() < stop) {
  const board = await (await fetch(match + '/leaderboard')).json()
  const state = await (await fetch(match)).json()
  if (!state.game.result && state.game.gameId!==game) {
    game=state.game.gameId
    for (const [i,token] of fans.entries()) {
      const res=await send(match+'/support',{gameId:game,team:(i%2?state.game.first:state.game.second).id},token)
      if (res.ok) supporters++
      else assert.equal(res.status,409)
    }
  }
  if (state.seq && last!==state.seq) {
    last=state.seq
    const res=await send(match+'/reactions',{game:state.game.gameId,seq:last,kind:last%6},fans[0])
    if (res.ok) reactions++
    else assert.equal(res.status,409)
  }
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
console.log({reactions,supporters})
assert.ok(reactions>0 && supporters>0)
