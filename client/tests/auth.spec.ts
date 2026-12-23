import { randomUUID } from 'node:crypto'
import { expect, test, type Page } from '@playwright/test'

const account = (page: Page) => page.getByRole('region', { name: 'Fan account' })
const button = (page: Page, name: string) => page.getByRole('button', { name, exact: true })

async function signup(page: Page) {
  const email = randomUUID() + '@example.test'
  const password = randomUUID()
  await button(page, 'Create account').click()
  const form = page.getByRole('dialog')
  await form.getByLabel('Display name').fill('Asha')
  await form.getByLabel('Email').fill(email)
  await form.getByLabel('Password', { exact: true }).fill(password)
  await form.getByRole('button', { name: 'Create account', exact: true }).click()
  await expect(account(page).getByRole('heading')).toHaveText('Asha')
  await expect(button(page, 'Sign out')).toBeFocused()
  return { email, password }
}

test.beforeEach(async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('status')).toHaveText('API connected')
})

test('signup, logout, duplicate signup and login use the real API', async ({ page }) => {
  const { email, password } = await signup(page)
  await button(page, 'Sign out').click()
  await expect(button(page, 'Sign in')).toBeFocused()
  await button(page, 'Create account').click()
  const form = page.getByRole('dialog')
  await form.getByLabel('Display name').fill('Another name')
  await form.getByLabel('Email').fill(email.toUpperCase())
  await form.getByLabel('Password', { exact: true }).fill(password)
  await form.getByRole('button', { name: 'Create account', exact: true }).click()
  await expect(form.getByRole('alert')).toContainText('already has an account')
  await button(page, 'Already have an account? Sign in').click()
  await expect(form.getByLabel('Email')).toHaveValue(email.toUpperCase())
  await expect(form.getByLabel('Password', { exact: true })).toHaveValue('')
  await form.getByLabel('Password', { exact: true }).fill(randomUUID())
  await form.getByRole('button', { name: 'Sign in', exact: true }).click()
  await expect(form.getByRole('alert')).toContainText('incorrect')
  await form.getByLabel('Password', { exact: true }).fill(password)
  await page.keyboard.press('Enter')
  await expect(account(page).getByRole('heading')).toHaveText('Asha')
  expect(new URL(page.url()).search).toBe('')
  expect(await page.evaluate(() => localStorage.length + sessionStorage.length)).toBe(0)
  await page.reload()
  await expect(account(page)).toContainText('guest')
})

test('Escape and close restore the original guest action', async ({ page }) => {
  const opener = button(page, 'Sign in')
  await opener.focus()
  await page.keyboard.press('Enter')
  const form = page.getByRole('dialog')
  await expect(form).toBeVisible()
  await expect(form.getByLabel('Email')).toBeFocused()
  await page.keyboard.press('Escape')
  await expect(form).toBeHidden()
  await expect(opener).toBeFocused()
  await button(page, 'Create account').click()
  await button(page, 'Close').click()
  await expect(button(page, 'Create account')).toBeFocused()
})

test('show password, network interruption and retry on a narrow screen', async ({ page }) => {
  await page.setViewportSize({ width: 320, height: 568 })
  await button(page, 'Sign in').click()
  const form = page.getByRole('dialog')
  const password = form.getByLabel('Password', { exact: true })
  await form.getByLabel('Email').fill('missing@example.test')
  await password.fill(randomUUID())
  await button(page, 'Show password').click()
  await expect(password).toHaveAttribute('type', 'text')
  await button(page, 'Hide password').click()
  await expect(password).toHaveAttribute('type', 'password')
  await page.route('**/api/auth/login', route => route.abort(), { times: 1 })
  const submit = form.getByRole('button', { name: 'Sign in', exact: true })
  await submit.click()
  await expect(form.getByRole('alert')).toContainText('connection')
  await submit.click()
  await expect(form.getByRole('alert')).toContainText('incorrect')
  expect(await form.evaluate(element => element.scrollWidth <= element.clientWidth)).toBe(true)
})

test('expiry returns the fan to guest access', async ({ page }) => {
  await page.clock.install()
  await signup(page)
  await page.clock.fastForward('01:00:02')
  await expect(account(page)).toContainText('Session expired')
  await expect(button(page, 'Sign in')).toBeVisible()
})
