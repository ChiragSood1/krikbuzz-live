import { test, expect } from '@playwright/test'

test('speech denial and editable retry without auto-send', async ({page}) => {
  await page.addInitScript(() => {
    let tries = 0
    Object.assign(window, { SpeechRecognition: class {
      start() {
        if (!tries++) Object.assign(this).onerror({error:'not-allowed'})
        else Object.assign(this).onresult({results:[[{transcript:'Current score'}]]})
        Object.assign(this).onend()
      }
    } })
  })
  await page.goto('/')
  const voice = page.getByText('Voice question',{exact:true})
  await voice.click()
  await expect(page.getByText(/permission denied/)).toBeVisible()
  await voice.click()
  await expect(page.getByLabel('Match question')).toHaveValue('Current score')
  await page.getByLabel('Match question').fill('Current score?')
})
