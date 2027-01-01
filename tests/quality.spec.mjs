import { test, expect } from '@playwright/test'
import AxeBuilder from '@axe-core/playwright'

const routes = ['dashboard', 'courses', 'course/ds', 'assignments', 'calendar', 'announcements', 'grades']
const titles = [
  'Dashboard',
  'My courses',
  'My courses',
  'Assignments',
  'Calendar',
  'Announcements',
  'Grades',
]
test('key pages have accessible structure, labels and colors', async ({ page }) => {
  test.setTimeout(120000)
  await page.goto('/')
  await expect(page.locator('.welcome')).toBeVisible()
  const results = []
  for (const [i, route] of routes.entries()) {
    await page.goto('/#/' + route)
    await expect(page).toHaveTitle(titles[i] + ' · NTU COOL')
    await expect(page.locator('#main h1')).toHaveCount(1)
    await page.evaluate(() => document.fonts.ready)
    const { violations } = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
      .analyze()
    for (const issue of violations) {
      const nodes = issue.nodes.slice(0, 3).map((n) => n.html.slice(0, 90) + ' ' + n.failureSummary)
      results.push([route, issue.id, issue.nodes.length, ...nodes])
    }
  }
  expect(results).toEqual([])
})

for (const lang of ['en', 'zh']) {
  test('phone to desktop layout stays in bounds · ' + lang, async ({ page }) => {
    test.setTimeout(120000)
    const errors = []
    page.on('pageerror', (e) => errors.push(e.message))
    await page.addInitScript(
      (code) =>
        localStorage.setItem(
          'cool-v1:profile',
          JSON.stringify({ workspace: 'demo', name: '', language: code }),
        ),
      lang,
    )
    await page.goto('/')
    await expect(page.locator('.welcome')).toBeVisible()
    for (const route of [...routes, 'settings']) {
      await page.goto('/#/' + route)
      if (route === 'settings') await expect(page.locator('.dialog-profile')).toBeVisible()
      else if (route !== 'dashboard') await page.waitForSelector('.page-' + route.split('/')[0])
      for (const width of [320, 360, 390, 560, 665, 768, 910, 937, 1024, 1100, 1152, 1280, 1536, 1920]) {
        await page.setViewportSize({ width, height: 830 })
        const result = await page.evaluate(async () => {
          await document.fonts.ready
          await new Promise((done) => requestAnimationFrame(done))
          const total = document.documentElement.scrollWidth
          const clipped = [
            ...document.querySelectorAll(
              '.account-options,.account-head,.task-main,.course-info,.section-title,.overview-grid .panel,.tool-actions,.month-top,.month-grid,.nav-item,.grade-top,.welcome-text',
            ),
          ]
            .filter((el) => el.clientWidth && el.scrollWidth - el.clientWidth > 2)
            .map((el) => [el.className, el.scrollWidth - el.clientWidth])
          return { total, clipped }
        })
        if (result.total > width || result.clipped.length) errors.push([route, width, result])
      }
    }
    expect(errors).toEqual([])
  })
}

test('mobile menus, dialogs and forms remain usable by keyboard and assistive technology', async ({
  page,
}) => {
  test.setTimeout(120000)
  await page.setViewportSize({ width: 375, height: 810 })
  await page.goto('/')
  await expect(page.locator('.welcome')).toBeVisible()
  const issues = []
  const check = async (view) => {
    const { violations } = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
      .analyze()
    for (const issue of violations)
      issues.push([view, issue.id, issue.nodes[0].html.slice(0, 100), issue.nodes[0].failureSummary])
  }
  await check('home')
  for (const [name, selector] of [
    ['profile', '.profile'],
    ['more', '.mobile-nav button:last-child'],
    ['task editor', '.add-task'],
    ['search', '.search-btn'],
    ['notifications', '.bell'],
    ['task', '.task-content'],
  ]) {
    await page.locator(selector).first().click()
    await expect(page.getByRole('dialog')).toBeVisible()
    await check(name)
    await page.keyboard.press('Escape')
    await expect(page.getByRole('dialog')).toHaveCount(0)
  }
  expect(issues).toEqual([])
})

test('the active assignment label and count fit narrow desktop sidebars with a long task list', async ({
  page,
}) => {
  await page.addInitScript(() => {
    const tasks = Array.from({ length: 120 }, (_, i) => ({
      id: 'task-' + i,
      title: 'Task ' + i,
      body: '',
      courseId: '',
      due: '',
      done: false,
    }))
    localStorage.setItem(
      'cool-v1:profile',
      JSON.stringify({ workspace: 'personal', language: 'en', name: '' }),
    )
    localStorage.setItem(
      'cool-v1:personal',
      JSON.stringify({ courses: [], events: [], announcements: [], grades: [], tasks }),
    )
  })
  await page.goto('/#/assignments')
  const selected = page.locator('.side-nav [aria-current=page]')
  await expect(selected).toHaveAccessibleName('Assignments 120')
  await expect(selected.locator('.count [aria-hidden]')).toHaveText('99+')
  await page.evaluate(() => document.fonts.ready)
  for (const width of [1100, 1199, 1200, 1280, 1350, 1439, 1440, 1650]) {
    await page.setViewportSize({ width, height: 540 })
    const layout = await selected.evaluate((button) => {
      const pill = button.querySelector('.count')
      return {
        fits: button.scrollWidth - button.clientWidth <= 2,
        margin: button.getBoundingClientRect().right - pill.getBoundingClientRect().right,
        count: pill.scrollWidth - pill.clientWidth <= 1,
      }
    })
    expect(layout.fits, String(width)).toBe(true)
    expect(layout.margin, String(width)).toBeGreaterThanOrEqual(6)
    expect(layout.count, String(width)).toBe(true)
  }
})
