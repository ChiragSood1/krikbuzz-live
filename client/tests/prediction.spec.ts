import { randomUUID } from 'node:crypto'
import { test, expect, type Page } from '@playwright/test'

async function signup(page: Page, name: string) {
  await page.goto('/')
  await page.getByRole('button', { name: 'Create account', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Display name').fill(name)
  await dialog.getByLabel('Email').fill(randomUUID() + '@example.test')
  await dialog.getByLabel('Password', { exact: true }).fill(randomUUID())
  await dialog.getByRole('button', { name: 'Create account', exact: true }).click()
  await expect(page.locator('.identity h2')).toHaveText(name)
}

test('two fans receive the same public board and recover private history after reconnect', async ({ page, browser, baseURL }) => {
  test.setTimeout(65000)
  const second = await browser.newPage({ baseURL, viewport: { width: 320, height: 720 } })
  const mine = 'Asha ' + randomUUID().slice(0, 6)
  const theirs = 'Ravi ' + randomUUID().slice(0, 6)
  try {
    await Promise.all([signup(page, mine), signup(second, theirs)])
    await page.locator('.dock a[href="#predict"]').click()
    // Wait for an active first half of a regular over to leave time for both HTTP requests.
    await expect.poll(async () => {
      const state = await (await page.request.get('/api/matches/demo')).json()
      return state.nextPrediction && !state.game.result && state.score.legalBalls % 6 < 4
        && state.score.legalBalls % 6 > 0 && (state.score.runsNeeded ?? 99) > 10
    }, { timeout: 40000, intervals: [500] }).toBeTruthy()
    const panel = page.getByRole('region', { name: 'Predictions' })
    const board = second.getByRole('region', { name: 'Leaderboard' })
    await panel.getByRole('button', { name: /^0-5/ }).click()
    await panel.getByRole('button',{name:'Lock Prediction'}).click()
    await expect(panel).toContainText('Submitted')
    await second.locator('.dock a[href="#chat"]').click()
    await second.locator('.community a[href="#ranks"]').click()
    await expect(board).toContainText(mine, { timeout: 10000 })
    await page.context().setOffline(true)
    await expect(page.locator('[data-connection]')).toHaveText('Offline')
    await second.locator('.dock a[href="#predict"]').click()
    await second.getByRole('region',{name:'Predictions'}).getByRole('button',{name:/^11\+/}).click()
    await second.getByRole('button',{name:'Lock Prediction'}).click()
    await second.locator('.dock a[href="#chat"]').click()
    await second.locator('.community a[href="#ranks"]').click()
    await expect(board).toContainText(theirs)
    await page.context().setOffline(false)
    await expect(page.locator('[data-connection=Live]')).toHaveText(/SYNCED \d{2}:\d{2}/)
    await page.locator('.dock a[href="#chat"]').click()
    await page.locator('.community a[href="#ranks"]').click()
    await expect(page.getByRole('region', { name: 'Leaderboard' })).toContainText(theirs)
    await page.getByText('My recent predictions').click()
    await expect(page.getByRole('region', { name: 'Leaderboard' })).toContainText('0-5')
    expect(await second.evaluate(() => document.documentElement.scrollWidth)).toBe(320)
  } finally { await second.close() }
})

test('a reaction reaches a second spectator without advancing their cursor artificially', async ({page,browser,baseURL})=>{
  test.setTimeout(100000)
  const other = await browser.newPage({baseURL})
  try {
    await signup(page,'Reaction fan')
    await other.goto('/')
    await expect(other.locator('[data-connection=Live]')).toBeVisible()
    await expect.poll(async () => {
      const s = await (await page.request.get('/api/matches/demo')).json()
      return !s.game.result && s.score.ballsRemaining > 2 && (s.score.runsNeeded ?? 20) > 12
        && s.score.legalBalls > 0 && s.score.wickets < 9
    }, {timeout:85000}).toBeTruthy()
    const shot=page.getByRole('button',{name:'Incredible shot'})
    await shot.click()
    const notice=page.getByText(/Reaction sent for/)
    await expect(notice).toBeVisible()
    const seq=(await notice.innerText()).split('#')[1]
    await expect(other.locator('.feed li[data-seq="'+seq+'"] [aria-label^="Incredible shot"]')).toBeAttached()
    await page.getByLabel('React to delivery').selectOption(seq!)
    await shot.click()
    await expect(page.getByText(/Already reacted/)).toBeVisible()
  } finally { await other.close() }
})

test('profile shows real badges and support persists across fan session restore', async ({page})=>{
  test.setTimeout(100000)
  await signup(page,'Club member')
  await page.locator('.dock a[href="#predict"]').click()
  const battle=page.getByRole('region',{name:'Fan battle'})
  await expect.poll(async () => {
    const s=await (await page.request.get('/api/matches/demo')).json()
    return !s.game.result && s.score.ballsRemaining>4 && (s.score.runsNeeded??30)>20 && s.score.wickets<8
  }, {timeout:85000}).toBeTruthy()
  await battle.getByRole('button').first().click()
  await expect(battle).toContainText('Locked')
  await page.reload()
  await expect(battle).toContainText('Locked')
  await page.getByText('Achievements · 0 of 7').click()
  await expect(page.locator('.medal')).toHaveCount(7)
  await expect(page.locator('#profile')).toContainText(/Wicket alerts unavailable|Web Push unavailable/)
})

test('notification deep link opens the requested historical delivery', async ({page})=>{
  const s=await (await page.request.get('/api/matches/demo')).json()
  const row=(await (await page.request.get('/api/matches/demo/balls?since='+(s.seq-1))).json()).balls[0]
  await page.goto('/#ball/'+[row.gameId,row.innings,row.over,row.seq].join('/'))
  await expect(page.getByRole('dialog')).toContainText('#'+row.seq)
  await expect(page.locator('[data-connection=Live]')).toBeVisible()
})
