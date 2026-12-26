import { test, expect } from '@playwright/test'

test('cold offline scorecard resumes from the sealed cursor', async ({ page, context, request }) => {
  test.setTimeout(65000)
  await page.goto('/')
  await expect(page.locator('[data-offline-ready=true]')).toBeVisible()
  await page.evaluate(() => navigator.serviceWorker.ready.then(() => true))
  await context.setOffline(true)
  await expect(page.locator('[data-connection]')).toHaveText('Offline')
  const since = Number(await page.locator('[data-cursor]').getAttribute('data-cursor'))
  const score = await page.locator('.score strong').textContent()
  await page.close()
  const next = await context.newPage()
  const frames: number[] = []
  next.on('websocket', ws => ws.on('framereceived', e => {
    const item = JSON.parse(e.payload.toString())
    if (item.type === 'ball') frames.push(item.seq)
  }))
  await next.goto('/')
  await expect(next.locator('[data-connection]')).toHaveText('Offline')
  await expect(next.locator('[data-cursor]')).toHaveAttribute('data-cursor', String(since))
  await expect(next.locator('.score strong')).toHaveText(score!)
  await expect(next.getByText(/Last updated/)).toBeVisible()
  await next.getByText('Full scorecard').click()
  await expect(next.getByText('Back to live')).toBeVisible()
  await expect(next.getByLabel('Match question')).toBeEditable()
  await expect(next.getByRole('button', {name:'Ask',exact:true})).toBeDisabled()
  await expect.poll(async () => (await (await request.get('/api/matches/demo')).json()).seq,
    {timeout:30000}).toBeGreaterThanOrEqual(since+6)
  await context.setOffline(false)
  await expect(next.locator('[data-connection]')).toHaveText('Live')
  const end = Number(await next.locator('[data-cursor]').getAttribute('data-cursor'))
  expect(frames.filter(n => n<=end)).toEqual(Array.from({length:end-since},(_,i)=>since+i+1))
  const recap = next.getByRole('region',{name:'While you were away'})
  await expect(recap).toBeVisible()
  await recap.locator('summary').first().click()
  await expect(recap.getByText(/Attempt/).first()).toBeVisible()
  await recap.getByText('Return to live').click()
  await expect(recap).toHaveCount(0)
  console.log('offline replay',since,end)
})

test('storage denial leaves live match usable', async ({page}) => {
  await page.addInitScript(() => Object.defineProperty(window, 'indexedDB', {get(){throw Error('Denied')}}))
  await page.goto('/')
  await expect(page.getByText(/Storage unavailable/)).toBeVisible()
  await expect(page.locator('[data-connection]')).toHaveText('Live')
})

test('new shell activation removes only old Krikbuzz caches and never caches requests', async ({page}) => {
  await page.goto('/api/health')
  await page.evaluate(async () => {
    await caches.open('krikbuzz-shell-old')
    await caches.open('other-app')
  })
  await page.goto('/')
  await expect(page.locator('[data-offline-ready=true]')).toBeVisible()
  const names = await page.evaluate(() => caches.keys())
  expect(names).toContain('other-app')
  expect(names).not.toContain('krikbuzz-shell-old')
  const files = await page.evaluate(async () => {
    const name = (await caches.keys()).find(k => k.startsWith('krikbuzz-shell-'))!
    return (await (await caches.open(name)).keys()).map(r => new URL(r.url).pathname)
  })
  expect(files).toContain('/index.html')
  expect(files.every(f=>!f.startsWith('/api') && !f.startsWith('/ws'))).toBe(true)
})
