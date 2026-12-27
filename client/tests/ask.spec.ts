import { expect, test } from '@playwright/test'

test('match question shows a fixed evidence cursor, stays readable during play and recovers from outages', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 720 })
  await page.goto('/')
  await expect(page.locator('[data-connection=Live]')).toHaveText(/SYNCED \d{2}:\d{2}/)
  const match = await (await page.request.get('/api/matches/demo')).json()
  const path = '**/api/matches/demo/ask'
  let failed = true
  await page.route(path, route => {
    expect(route.request().postDataJSON()).toEqual({ question: 'What is the score?' })
    if (failed) return route.fulfill({ status: 503 })
    return route.fulfill({ json: {
      answer: 'Test score', gameId: match.game.gameId, asOfSeq: match.seq,
      evidence: [{ seq: match.seq, innings: 1, over: 1, attempt: 1, bowler: 'A', batter: 'B',
        outcome: 'NO_BALL', runs: 5, batRuns: 4, score: '5/0' }],
    } })
  })
  const ask = page.getByRole('region', { name: 'Ask the match' })
  await ask.getByRole('textbox').fill('What is the score?')
  await ask.getByRole('button', { name: 'Ask', exact: true }).click()
  await expect(ask).toContainText('unavailable')
  await expect(ask.locator('[aria-live="polite"]')).toContainText('unavailable')
  failed = false
  await ask.getByRole('button', { name: 'Ask', exact: true }).click()
  await ask.getByText('Inspect deliveries', { exact: false }).click()
  await expect(ask).toContainText('4 off bat')
  await expect.poll(async () => Number(await page.locator('[data-cursor]').getAttribute('data-cursor')),
    { timeout: 8000 }).toBeGreaterThan(match.seq)
  await expect(ask).toContainText('As of delivery #' + match.seq)
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(320)
})
