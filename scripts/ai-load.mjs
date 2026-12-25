// Requires the disposable local app on 18080 with an on-device model. Never target public data.
import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { setTimeout as delay } from 'node:timers/promises'

if (process.env.LOCAL_INFERENCE !== '1') throw Error('Confirm on-device inference with LOCAL_INFERENCE=1')
const base = 'http://127.0.0.1:18080/api'
const send = (path, body, token) => fetch(base + path, {
  method: 'POST', headers: { 'Content-Type': 'application/json', ...(token && { Authorization: 'Bearer ' + token }) },
  body: JSON.stringify(body),
})
const signup = await send('/auth/signup', { name: 'Load test', email: randomUUID() + '@example.test', password: randomUUID() })
assert.equal(signup.status, 201)
const { token } = await signup.json()
const questions = ['Who is the highest scorer?', 'Which over was the most expensive?', 'What is the current partnership?']
const stop = Date.now() + 140000
let count = 0
while (Date.now() < stop) {
  const [post, ask] = await Promise.all([
    send('/matches/demo/chat', { text: 'Following the match live! ' + (count + 1) }, token),
    send('/matches/demo/ask', { question: questions[count % questions.length] }),
  ])
  const reply = await ask.json()
  console.log({ post: post.status, ask: ask.status, seq: reply.asOfSeq, evidence: reply.evidence?.length })
  assert.equal(post.status, 201)
  assert.equal(ask.status, 200)
  assert.ok(reply.asOfSeq && reply.answer && !reply.answer.startsWith('I can only'))
  count++
  await delay(9000)
}
console.log({ pairs: count })
