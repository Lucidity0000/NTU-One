// Exercise the actual contents of the APK in Chromium with only the local WebView origin.
// Installation, intents and the Android system picker still need a device or emulator.
import { chromium, expect } from '@playwright/test'
import { execFileSync } from 'node:child_process'
import { existsSync } from 'node:fs'
import { extname } from 'node:path'

const apk = process.argv[2] || 'release/NTU-One.apk'
const origin = 'https://appassets.androidplatform.net'
const mime = {
  '.html': 'text/html',
  '.js': 'text/javascript',
  '.css': 'text/css',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.woff2': 'font/woff2',
  '.webmanifest': 'application/manifest+json',
}
const web = new Map()
for (const name of execFileSync('unzip', ['-Z1', apk], { encoding: 'utf8' }).trim().split('\n')) {
  if (!name.startsWith('assets/planner/')) continue
  const path = name.slice('assets/planner'.length)
  web.set(path, execFileSync('unzip', ['-p', apk, name], { maxBuffer: 5_000_000 }))
}
const policy =
  "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self'; worker-src 'self'; manifest-src 'self'; base-uri 'none'; form-action 'none'; frame-src 'none'; object-src 'none'; connect-src 'none'"
const browser = await chromium.launch({
  executablePath:
    process.env.CHROMIUM_PATH || (existsSync('/usr/bin/chromium') ? '/usr/bin/chromium' : undefined),
})
try {
  for (const locale of ['en-US', 'zh-TW']) {
    const page = await browser.newPage({
      locale,
      viewport: { width: 384, height: 750 },
      isMobile: true,
      hasTouch: true,
      timezoneId: 'Asia/Taipei',
    })
    const issues = []
    page.on('pageerror', (e) => issues.push(e.message))
    page.on('console', (e) => {
      if (e.type() === 'error') issues.push(e.text())
    })
    await page.route('**/*', (route) => {
      const url = new URL(route.request().url())
      const path = url.pathname === '/' ? '/index.html' : url.pathname
      if (url.origin !== origin || !web.has(path)) {
        issues.push(url.href)
        return route.abort()
      }
      return route.fulfill({
        contentType: mime[extname(path)],
        headers: { 'Content-Security-Policy': policy, 'X-Content-Type-Options': 'nosniff' },
        body: web.get(path),
      })
    })
    await page.context().setOffline(true)
    await page.goto(origin + '/')
    await expect(page.locator('.welcome')).toBeVisible()
    await expect(page.locator('html')).toHaveAttribute('lang', locale === 'en-US' ? 'en' : 'zh-Hant')
    await page.evaluate(async () => {
      await document.fonts.ready
      await Promise.all([...document.images].map((image) => image.decode()))
    })
    await expect(page.locator('.home-courses .course-card')).toHaveCount(3)
    const button = (name) => page.getByRole('button', { name, exact: true })
    const modal = () => page.getByRole('dialog')
    if (locale === 'zh-TW') {
      await page.locator('.profile').tap()
      await expect(button('設定')).toHaveCount(0)
      await expect(page.getByText('Android 版 · 僅儲存於此裝置')).toBeVisible()
      await expect(button('安裝應用程式')).toHaveCount(0)
    } else {
      await page.evaluate(() => {
        const channel = new MessageChannel()
        window.exportsFromApp = []
        channel.port1.onmessage = (event) => window.exportsFromApp.push(event.data)
        window.postMessage('NTU_COOL_EXPORT_V1', location.origin, [channel.port2])
      })
      await page.locator('.profile').tap()
      await expect(button('Install app')).toHaveCount(0)
      await button('Import calendar').tap()
      await page.locator('dialog input[type=file]').setInputFiles({
        name: 'class.ics',
        mimeType: 'text/calendar',
        buffer: Buffer.from(
          'BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:assignment-555\r\nSUMMARY:Field report [Ecology]\r\nDTSTART:20270101T080000Z\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n',
        ),
      })
      await expect(page.locator('.preview-summary')).toContainText('1 task')
      await modal().getByRole('button', { name: 'Import calendar', exact: true }).tap()
      await expect(page.locator('.task-row')).toContainText('Field report')
      await page.locator('.task-row button').first().tap()
      await page.getByLabel('My notes').fill('Private field notes')
      await button('Save note').tap()
      await page.evaluate(() =>
        document.querySelector('dialog[open]').dispatchEvent(new Event('cancel', { cancelable: true })),
      )
      await expect(modal()).toHaveCount(0)
      const nav = page.locator('.mobile-nav')
      await expect(nav.getByRole('button', { name: 'Calendar' })).toHaveCount(0)
      await expect(nav.getByRole('button', { name: 'Grades' })).toBeVisible()
      await nav.getByRole('button', { name: /^Tasks/ }).tap()
      await expect(page.locator('.month-day')).toHaveCount(7)
      await page.getByRole('button', { name: /Expand calendar/ }).tap()
      await expect(page.locator('.month-day').first()).toBeVisible()
      expect(await page.locator('.month-day').count()).toBeGreaterThanOrEqual(28)
      await button('Export calendar').tap()
      await page.waitForFunction(() => window.exportsFromApp.length === 1)
      const ics = await page.evaluate(() => window.exportsFromApp[0])
      expect(ics).toMatch(/^NTU-COOL\.ics\nBEGIN:VCALENDAR/)
      expect(ics).toContain('Field report')
      expect(ics).not.toContain('Private field notes')
      await page.locator('.profile').tap()
      await expect(button('Settings')).toHaveCount(0)
      await button('Download backup').tap()
      await page.waitForFunction(() => window.exportsFromApp.length === 2)
      const backup = await page.evaluate(() => window.exportsFromApp[1])
      expect(backup).toMatch(/^NTU-COOL-\d{4}-\d{2}-\d{2}\.json\n/)
      expect(JSON.parse(backup.split('\n')[1]).tasks[0].memo).toBe('Private field notes')
      await page.reload()
      await button('Home').tap()
      await expect(page.locator('.task-row')).toContainText('Field report')
    }
    expect(issues).toEqual([])
    console.log('Passed offline APK content checks in ' + locale)
    await page.close()
  }
} finally {
  await browser.close()
}
