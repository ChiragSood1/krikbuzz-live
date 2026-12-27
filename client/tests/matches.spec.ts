import { expect, test } from '@playwright/test'

test('the packaged demo advances on its own and replays every new delivery', async ({ request }) => {
  const response = await request.get('/api/matches/demo')
  expect(response.status()).toBe(200)
  const snapshot = await response.json()
  expect(snapshot.id).toBe('demo')
  expect(snapshot.simulated).toBe(true)
  const since = snapshot.seq
  expect(Number.isSafeInteger(since)).toBe(true)

  const url = '/api/matches/demo/balls?since=' + since
  await expect.poll(async () => {
    const replay = await request.get(url)
    expect(replay.status()).toBe(200)
    return (await replay.json()).balls.length
  }, { timeout: 12_000, intervals: [500] }).toBeGreaterThanOrEqual(3)

  const { balls } = await (await request.get(url)).json()
  for (let i = 0; i < balls.length; i++) {
    expect(balls[i]).toMatchObject({ type: 'ball', seq: since + i + 1, matchId: 'demo' })
    if (i > 0) {
      // Server generation times only. No WebSocket latency is measured here.
      const gap = Date.parse(balls[i].createdAt) - Date.parse(balls[i - 1].createdAt)
      expect(gap).toBeGreaterThan(0)
      expect(gap).toBeLessThanOrEqual(3000)
    }
  }
})

test('the historical T20 identifies both teams and loads both crests', async ({page,request})=>{
  const {game} = await (await request.get('/api/matches/demo')).json()
  expect(game.oversPerInnings).toBe(20)
  expect(game.first.players[1].name).toBe('Virat Kohli')
  expect(game.second.players[0].name).toBe('Rohit Sharma')
  await page.goto('/')
  await expect(page.locator('.match .tag')).toContainText(/REPLAY|FINAL/)
  await expect(page.locator('.fixture')).toContainText('7 APR 2025')
  for (const team of ['RCB','MI']) {
    const logo = page.locator('.match img[alt="'+team+'"]')
    await expect(logo).toBeVisible()
    await expect.poll(()=>logo.evaluate(el=>(el as HTMLImageElement).naturalWidth)).toBeGreaterThan(0)
  }
})
