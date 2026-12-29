import { test, expect } from '@playwright/test'
import { existsSync } from 'node:fs'
import { resolve } from 'node:path'
const filename = resolve('release/NTU-COOL.html')

test('single-file edition loads without network and supports imports and persistence', async ({
  page,
  context,
  browserName,
}) => {
  test.skip(!existsSync(filename), 'Run npm run portable to generate the single file first')
  const errors = [],
    requests = []
  page.on('pageerror', (e) => errors.push(e.message))
  // Managed Chromium disallows file URLs. Supply exactly one local HTML response
  // offline and fail if the app requests any other resource over HTTP.
  await page.route('**/*', async (route) => {
    const request = route.request()
    if (request.isNavigationRequest() && new URL(request.url()).pathname === '/standalone.html') {
      return route.fulfill({ path: filename, contentType: 'text/html; charset=utf-8' })
    }
    if (/^https?:/.test(request.url())) requests.push(request.url())
    return route.abort()
  })
  // Firefox rejects the initial navigation before routing in offline mode.
  // The handler above still blocks and records every other HTTP request.
  if (browserName === 'chromium') await context.setOffline(true)
  await page.goto('/standalone.html')
  await expect(page.locator('.welcome')).toBeVisible()
  await expect(page.locator('.course-card')).toHaveCount(3)
  const assets = await page.evaluate(() => ({
    images: [...document.images].every((image) => image.complete && image.naturalWidth > 0),
    banner: getComputedStyle(document.querySelector('.welcome-art')).backgroundImage.includes('blob:'),
  }))
  expect(assets).toEqual({ images: true, banner: true })
  await page.getByRole('button', { name: /Account menu/ }).click()
  await page.getByRole('button', { name: 'Import calendar' }).click()
  await page.locator('input[type=file]').setInputFiles({
    name: 'calendar.ics',
    mimeType: 'text/calendar',
    buffer: Buffer.from(
      'BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nSUMMARY:Hello [Study]\r\nUID:assignment_443\r\nDTSTART:20270130T010000Z\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n',
    ),
  })
  await page.getByRole('dialog').getByRole('button', { name: 'Import calendar' }).click()
  await expect(page.locator('.task-row')).toContainText('Hello')
  await page.reload()
  await expect(page.locator('.task-row')).toContainText('Hello')
  expect(errors).toEqual([])
  expect(requests).toEqual([])
})
