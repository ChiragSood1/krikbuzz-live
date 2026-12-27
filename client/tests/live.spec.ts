import { expect, test, type Page } from '@playwright/test'
import { Replay } from '../src/live/model'
import type { Ball, Snapshot } from '../src/live/model'

const live = (page: Page) => expect(page.locator('[data-connection=Live]')).toHaveText(/SYNCED \d{2}:\d{2}/, { timeout: 12000 })
const seq = async (page: Page) => Number(await page.locator('[data-cursor]').getAttribute('data-cursor'))

test('two tabs advance independently, reload and recover exclusively after a disconnect', async ({ page, context, request }) => {
  const second = await context.newPage()
  const reconnect: number[] = []
  const frames: number[] = []
  page.on('websocket', ws => {
    reconnect.push(Number(new URL(ws.url()).searchParams.get('since')))
    ws.on('framereceived', event => {
      const frame = JSON.parse(event.payload.toString())
      if (frame.type === 'ball') frames.push(frame.seq)
    })
  })
  await Promise.all([page.goto('/'), second.goto('/')])
  await Promise.all([live(page), live(second)])
  const start = await seq(page)
  await expect.poll(async () => Math.min(await seq(page), await seq(second)),
    { timeout: 8000 }).toBeGreaterThan(start)
  await second.reload()
  await live(second)
  expect(await seq(second)).toBeGreaterThan(start)
  await context.setOffline(true)
  await expect(page.locator('[data-connection]')).toHaveText('Offline')
  const saved = await seq(page)
  frames.length = 0
  const path = '/api/matches/demo/balls?since=' + saved
  await expect.poll(async () => (await (await request.get(path)).json()).balls.length,
    { timeout: 10000 }).toBeGreaterThanOrEqual(2)
  expect(await seq(page)).toBe(saved)
  await context.setOffline(false)
  await Promise.all([live(page), live(second)])
  const end = await seq(page)
  expect(reconnect.at(-1)).toBe(saved)
  expect(end).toBeGreaterThanOrEqual(saved + 2)
  const { balls }: { balls: Ball[] } = await (await request.get(path)).json()
  expect(frames.filter(n => n <= end)).toEqual(balls.filter(b => b.seq <= end).map(b => b.seq))
  await expect.poll(() => page.evaluate(async () => {
    const db = await new Promise<IDBDatabase>(resolve => {
      const open = indexedDB.open('krikbuzz-feed')
      open.onsuccess = () => resolve(open.result)
    })
    return new Promise<number>(resolve => {
      const read = db.transaction('matches').objectStore('matches').get('demo')
      read.onsuccess = () => {
        const view = read.result
        resolve(view?.snapshot.seq === view?.balls.at(-1)?.seq ? view?.snapshot.seq ?? -1 : -1)
        db.close()
      }
    })
  })).toBeGreaterThanOrEqual(end)
})

test('real snapshot replay rejects gaps, ignores duplicates and seals only the matching score', async ({ request }) => {
  const before: Snapshot = await (await request.get('/api/matches/demo')).json()
  await expect.poll(async () => (await (await request.get('/api/matches/demo')).json()).seq,
    { timeout: 9000 }).toBeGreaterThan(before.seq + 1)
  const after: Snapshot = await (await request.get('/api/matches/demo')).json()
  const { balls }: { balls: Ball[] } = await (await request.get('/api/matches/demo/balls?since=' + before.seq)).json()
  const pending = new Replay({ snapshot: before, balls: [] })
  expect(() => pending.accept(balls[1]!)).toThrow('Missing ball')
  pending.accept(balls[0]!)
  expect(() => pending.seal(after)).toThrow('Unconfirmed score')
  const interval = balls.filter(b => b.seq <= after.seq)
  interval.forEach(b => pending.accept(b))
  expect(pending.seal(after)).toEqual({ snapshot: after, balls: interval })
})

test('real player tables, feed and delivery detail remain usable at four widths', async ({ page }) => {
  await page.goto('/')
  await live(page)
  for (const width of [320, 390, 768, 1440]) {
    await page.setViewportSize({ width, height: 844 })
    if (width<1024) await page.locator('.dock a[href="#card"]').click()
    await expect(page.locator('.team h2')).toHaveCount(2)
    await expect(page.getByRole('table')).toHaveCount(2)
    await expect(page.locator('.score strong')).toHaveText(/^\d+\/\d+$/)
    await expect(page.locator('.stand')).toContainText('partnership', { ignoreCase: true })
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(width)
  }
  await page.setViewportSize({ width: 320, height: 720 })
  await page.locator('.dock a[href="#live"]').click()
  await page.locator('.recent button').last().click()
  await expect(page.getByRole('dialog')).toContainText('Attempt')
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).toBeHidden()
  await page.locator('.dock a[href="#card"]').click()
  await page.getByRole('button', { name: 'Current players' }).click()
  await page.getByRole('button', { name: 'Full scorecard' }).click()
  await expect(page.locator('.extras')).toBeVisible()
  await page.getByRole('button', { name: 'Current players' }).click()
  await page.locator('.dock a[href="#live"]').click()
  await page.getByRole('combobox', { name: 'Filter deliveries' }).selectOption('Wickets')
  await expect(page.locator('.feed li:not(:has(.out))')).toHaveCount(0)
})

test('interrupted replay retries from the sealed cursor and ignores a duplicate and a late side event',
  async ({ page, request }) => {
    // Control the transport boundary, while using real server deliveries and their actual scores.
    const initial: Snapshot = await (await request.get('/api/matches/demo')).json()
    await expect.poll(async () => (await (await request.get('/api/matches/demo')).json()).seq,
      { timeout: 10000 }).toBeGreaterThan(initial.seq + 1)
    const confirmed: Snapshot = await (await request.get('/api/matches/demo')).json()
    const { balls }: { balls: Ball[] } = await (await request.get('/api/matches/demo/balls?since=' + initial.seq)).json()
    const history = balls.filter(b => b.seq <= confirmed.seq)
    await page.route('**/api/matches/demo', route => route.fulfill({ json: initial }))
    const attempts: number[] = []
    let resume!: () => void
    await page.routeWebSocket('**/ws?*', ws => {
      attempts.push(Number(new URL(ws.url()).searchParams.get('since')))
      ws.send(JSON.stringify(history[0]))
      if (attempts.length === 1) {
        void ws.close({ code: 1011, reason: 'interrupt replay' })
        return
      }
      resume = () => {
        for (const ball of history) ws.send(JSON.stringify(ball))
        ws.send(JSON.stringify({ type: 'score', snapshot: confirmed }))
        ws.send(JSON.stringify({ type: 'commentary', snapshot: initial, seq: initial.seq }))
      }
    })
    await page.goto('/')
    await expect.poll(() => attempts.length).toBe(2)
    await expect(page.locator('[data-connection]')).toHaveText('Catching up')
    expect(await seq(page)).toBe(initial.seq)
    expect(attempts).toEqual([initial.seq, initial.seq])
    resume()
    await live(page)
    expect(await seq(page)).toBe(confirmed.seq)
    await expect(page.locator('.score strong')).toHaveText(confirmed.score.runs + '/' + confirmed.score.wickets)
  })

test('game rollover unmounts the old players, reactions and timeline exactly once',async ({page,request})=>{
  // A real scorecard with synthetic game identifiers isolates React component identity.
  const initial:Snapshot=await (await request.get('/api/matches/demo')).json()
  const {balls}=await (await request.get('/api/matches/demo/balls?since='+Math.max(0,initial.seq-1))).json()
  const ball=balls[0]
  expect(ball).toBeDefined()
  await page.route('**/api/matches/demo',r=>r.fulfill({json:initial}))
  let roll!:(step:number)=>void
  await page.routeWebSocket('**/ws?*',ws=>{
    ws.send(JSON.stringify({type:'score',snapshot:initial}))
    roll=(step)=>{
      const gameId=initial.game.gameId+step
      const seq=initial.seq+step
      ws.send(JSON.stringify({...ball,seq,gameId,innings:initial.innings}))
      ws.send(JSON.stringify({type:'score',snapshot:{...initial,seq,game:{...initial.game,gameId}}}))
    }
  })
  await page.goto('/')
  await live(page)
  for (const step of [1,2]) {
    roll(step)
    await expect(page.locator('[data-game]')).toHaveAttribute('data-game',String(initial.game.gameId+step))
    for (const selector of ['.players','.reactions','.timeline']) await expect(page.locator(selector)).toHaveCount(1)
  }
})
