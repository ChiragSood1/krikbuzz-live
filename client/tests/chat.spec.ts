import { expect, test } from '@playwright/test'

test('chat renders untrusted history as text and recovers from the last ID', async ({ page, context }) => {
  const text = '<img src=x onerror=alert(1)>'
  let cursor = ''
  await page.route('**/api/matches/demo/chat*', route => {
    cursor = new URL(route.request().url()).searchParams.get('since') ?? ''
    return route.fulfill({ json: cursor === '' ? [{ name: 'Test', matchId: 'demo', id: 5, text }] :
      [{ name: 'Test', matchId: 'demo', id: 6, text: 'Recovered' }] })
  })
  await page.goto('/')
  await page.locator('.dock a[href="#chat"]').click()
  const chat = page.getByRole('region', { name: 'Fan chat' })
  await expect(chat).toContainText(text)
  await expect(chat.locator('img')).toHaveCount(0)
  await context.setOffline(true)
  await expect(chat).toContainText('paused')
  await context.setOffline(false)
  await expect(chat).toContainText('Recovered')
  expect(cursor).toBe('5')
  await expect(chat.locator('li')).toHaveCount(2)
  await chat.getByRole('button').click()
  await expect(page.getByRole('dialog')).toBeVisible()
})
