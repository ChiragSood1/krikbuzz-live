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
    // Wait for an active first half of a regular over to leave time for both HTTP requests.
    await expect.poll(async () => {
      const state = await (await page.request.get('/api/matches/demo')).json()
      return state.nextPrediction && !state.game.result && state.score.legalBalls % 6 < 4
        && state.score.legalBalls % 6 > 0 && (state.score.runsNeeded ?? 99) > 10
    }, { timeout: 40000, intervals: [500] }).toBeTruthy()
    const panel = page.getByRole('region', { name: 'Predictions' })
    const board = second.getByRole('region', { name: 'Leaderboard' })
    await panel.getByRole('button', { name: /^0-5/ }).click()
    await expect(panel).toContainText('Submitted')
    await expect(board).toContainText(mine, { timeout: 10000 })
    await page.context().setOffline(true)
    await expect(page.locator('[data-connection]')).toHaveText('Offline')
    await second.locator('.choices button').last().click()
    await expect(board).toContainText(theirs)
    await page.context().setOffline(false)
    await expect(page.locator('[data-connection]')).toHaveText('Live')
    await expect(page.getByRole('region', { name: 'Leaderboard' })).toContainText(theirs)
    await page.getByText('My recent predictions').click()
    await expect(page.getByRole('region', { name: 'Leaderboard' })).toContainText('0-5')
    expect(await second.evaluate(() => document.documentElement.scrollWidth)).toBe(320)
  } finally { await second.close() }
})

test('a reaction reaches a second spectator without advancing their cursor artificially', async ({page,browser,baseURL})=>{
  const other = await browser.newPage({baseURL})
  try {
    await signup(page,'Reaction fan')
    await other.goto('/')
    await expect(other.locator('[data-connection=Live]')).toBeVisible()
    await expect.poll(async () => {
      const s = await (await page.request.get('/api/matches/demo')).json()
      return !s.game.result && s.score.ballsRemaining > 2 && (s.score.runsNeeded ?? 20) > 12
        && s.score.legalBalls > 0 && s.score.wickets < 9
    }, {timeout:25000}).toBeTruthy()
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
