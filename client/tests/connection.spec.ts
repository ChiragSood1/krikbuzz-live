import { expect, test } from '@playwright/test'

test('root checks the real API on the same origin', async ({ page, baseURL }) => {
  const health = page.waitForResponse(new URL('/api/health', baseURL).href)
  await page.goto('/')
  const response = await health
  expect(response.status()).toBe(200)
  expect(await response.json()).toEqual({ status: 'ok' })
  await expect(page.getByRole('status')).toHaveText('API connected')
  expect(await page.evaluate(() => document.body.scrollWidth <= innerWidth)).toBe(true)
})

test('a failed check can be retried with the keyboard', async ({ page }) => {
  await page.route('**/api/health', route => route.abort(), { times: 1 })
  await page.goto('/')
  await expect(page.getByRole('status')).toHaveText('API unavailable')
  for (let step = 0; step < 25; step++) {
    await page.keyboard.press('Tab')
    if (await page.evaluate(() => document.activeElement?.textContent === 'Retry')) break
  }
  await expect(page.getByRole('button', { name: 'Retry', exact: true })).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(page.getByRole('status')).toHaveText('API connected')
})

test('HTML with a successful status cannot impersonate health', async ({ page }) => {
  await page.route('**/api/health', route => route.fulfill({
    contentType: 'text/html',
    body: '<html></html>',
  }))
  await page.goto('/')
  await expect(page.getByRole('status')).toHaveText('API unavailable')
})

test('unknown routes stay missing and the socket requires an upgrade', async ({ request }) => {
  for (const path of ['/api/unknown', '/ws', '/ws/unknown']) {
    const response = await request.get(path, { headers: { Accept: 'text/html' } })
    expect(response.status()).toBe(path === '/ws' ? 400 : 404)
    expect(await response.text()).not.toContain('id="root"')
  }
})

test('a pending check times out and enables retry', async ({ page }) => {
  await page.route('**/api/health', async route => {
    await new Promise(resolve => setTimeout(resolve, 6000))
    await route.abort()
  })
  await page.goto('/')
  await expect(page.getByRole('status')).toHaveText('Checking API…')
  await expect(page.getByRole('button', { name: 'Check again' })).toBeDisabled()
  await expect(page.getByRole('status')).toHaveText('API unavailable', { timeout: 8000 })
  await expect(page.getByRole('button', { name: 'Retry', exact: true })).toBeEnabled()
})
