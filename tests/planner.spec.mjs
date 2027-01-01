import { test, expect } from '@playwright/test'
const btn = (page, name) => page.getByRole('button', { name, exact: true })
const field = (page, name) => page.getByLabel(name, { exact: true })
const dialog = (page) => page.getByRole('dialog')
const row = (page, label) => page.locator('.task-row').filter({ hasText: label })
const openMenu = (page) => page.getByRole('button', { name: /Account menu/ }).click()

test.beforeEach(async ({ page }) => {
  await page.clock.setFixedTime(new Date('2026-12-30T02:00:00Z'))
  await page.goto('/')
  await expect(page.getByRole('heading', { name: /Good morning, Alex/ })).toBeVisible()
})

test('dashboard reflects course favorites, search keyboard selection and navigation', async ({ page }) => {
  const first = page.locator('.home-courses .course-card').first()
  await expect(first).toContainText('Data Structures')
  await btn(page, 'Remove from favorites · Data Structures').click()
  await expect(first).toContainText('Linear Algebra')
  await expect(page.locator('.favorites')).not.toContainText('Data Structures')
  await page.reload()
  await expect(first).toContainText('Linear Algebra')
  await page.keyboard.press('Control+k')
  await dialog(page).getByRole('combobox').fill('CSIE 1212')
  await page.keyboard.press('Enter')
  await expect(page.getByRole('heading', { level: 1 })).toHaveText('Data Structures')
  await btn(page, 'Favorite').click()
  await expect(btn(page, 'Favorited')).toBeVisible()
  await btn(page, 'All courses').click()
  await expect(page.locator('.course-card')).toHaveCount(6)
  await page.getByRole('searchbox').fill('Jason Chen')
  await expect(page.locator('.course-card')).toHaveCount(1)
  await expect(page.locator('.course-card')).toContainText('Microeconomics')
})

test('task lifecycle updates the course, calendar and dashboard across reloads', async ({ page }) => {
  await btn(page, 'Add task').click()
  await field(page, 'Task name').fill('Graph exercise')
  await dialog(page).getByRole('combobox', { name: 'Course' }).selectOption('ds')
  await field(page, 'Description').fill('Bring notes')
  await btn(page, 'Save').click()
  await expect(row(page, 'Graph exercise')).toBeVisible()
  await row(page, 'Graph exercise').getByRole('button').click()
  await expect(dialog(page)).toContainText('Bring notes')
  await dialog(page).getByRole('textbox', { name: 'My notes' }).fill('Chapters 1 and 2')
  await btn(page, 'Save note').click()
  await btn(page, 'Edit task').click()
  await field(page, 'Task name').fill('Graph exercise 2')
  await btn(page, 'Save').click()
  await expect(dialog(page)).toContainText('Graph exercise 2')
  await btn(page, 'Close').click()
  await btn(page, 'View all tasks').click()
  await field(page, 'Filter by course').selectOption('ds')
  await expect(page.locator('.task-row')).toHaveCount(2)
  await row(page, 'Graph exercise 2').getByRole('checkbox').click()
  await expect(row(page, 'Graph exercise 2')).toHaveCount(0)
  await btn(page, 'Undo').click()
  await expect(row(page, 'Graph exercise 2')).toHaveCount(1)
  await row(page, 'Graph exercise 2').getByRole('checkbox').click()
  await page.reload()
  await page.getByRole('button', { name: /^Completed/ }).click()
  await row(page, 'Graph exercise 2').getByRole('button').click()
  await expect(dialog(page).getByRole('textbox', { name: 'My notes' })).toHaveValue('Chapters 1 and 2')
  await btn(page, 'Reopen task').click()
  await btn(page, 'Close').click()
  await page
    .locator('.side-nav')
    .getByRole('button', { name: /^Tasks/ })
    .click()
  await btn(page, 'Today').click()
  await expect(row(page, 'Graph exercise 2')).toBeVisible()
  await row(page, 'Graph exercise 2').getByRole('button').click()
  await btn(page, 'Edit task').click()
  await field(page, 'Due date').fill('2027-01-02')
  await btn(page, 'Save').click()
  await expect(page).toHaveURL(/calendar\/2027-01-02$/)
  await expect(page.locator('.agenda')).toContainText('Graph exercise 2')
  await expect(row(page, 'Graph exercise 2')).toContainText('Personal deadline')
  await row(page, 'Graph exercise 2').getByRole('button').click()
  await btn(page, 'Edit task').click()
  await btn(page, 'Delete').click()
  await btn(page, 'Delete permanently').click()
  await expect(row(page, 'Graph exercise 2')).toHaveCount(0)
})

test('one announcements list, unread state, saved posts and global search work together', async ({
  page,
}) => {
  await expect(page.locator('.bell')).toHaveCount(0)
  await expect(page.locator('.side-nav').getByRole('button', { name: 'Calendar' })).toHaveCount(0)
  await btn(page.locator('.side-nav'), 'Announcements').click()
  await page.getByRole('button', { name: /^Unread.*2/ }).click()
  await page.getByText('Midterm exam scope and seating plan').click()
  await expect(dialog(page)).toContainText('handwritten A4 sheet')
  await btn(dialog(page), 'Save announcement').click()
  await btn(page, 'Close').click()
  await expect(page.locator('.announcement-line')).toHaveCount(1)
  await btn(page, 'Mark all read').click()
  await expect(page.getByText('All caught up', { exact: true })).toBeVisible()
  await btn(page, 'All announcements').click()
  await btn(page, 'Saved').click()
  await expect(page.locator('.announcement-line')).toHaveCount(2)
  await page.reload()
  await btn(page, 'Saved').click()
  await expect(page.getByText('Midterm exam scope and seating plan')).toBeVisible()
  await page.getByRole('button', { name: /Search anything/ }).click()
  await dialog(page).getByRole('combobox').fill('handwritten')
  await dialog(page).getByRole('option').first().click()
  await btn(page, 'Mark unread').click()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('button', { name: /^Unread.*1/ })).toBeVisible()
})

test('personal planner keeps classes and grades separate from the demo', async ({ page }) => {
  await openMenu(page)
  await btn(page, 'Exit demo').click()
  await btn(page, 'Add course').click()
  await field(page, 'Course name').fill('Research Methods')
  await field(page, 'Course code').fill('SOC 1')
  await field(page, 'Instructor').fill('Professor Lu')
  await field(page, 'NTU COOL link').fill('https://example.org')
  await btn(page, 'Save').click()
  await expect(page.getByRole('alert')).toContainText('cool.ntu.edu.tw')
  await field(page, 'NTU COOL link').fill('https://cool.ntu.edu.tw/courses/7')
  await btn(page, 'Save').click()
  await page.locator('.course-content').first().click()
  await expect(page.getByRole('link', { name: 'Open course' })).toHaveAttribute(
    'href',
    'https://cool.ntu.edu.tw/courses/7',
  )
  await expect(page.getByRole('link', { name: 'Modules' })).toHaveAttribute(
    'href',
    'https://cool.ntu.edu.tw/courses/7/modules',
  )
  await btn(page, 'Add class time').click()
  await field(page, 'Location').fill('Library')
  await field(page, 'End (Taipei)').fill('08:00')
  await btn(page, 'Save').click()
  await expect(page.getByRole('alert')).toContainText('after')
  await field(page, 'End (Taipei)').fill('11:30')
  await field(page, 'Repeat weekly').check()
  await btn(page, 'Save').click()
  await expect(page.locator('.event-row')).toContainText('Library')
  await btn(page.locator('.course-tabs'), 'Grades').click()
  await btn(page, 'Add grade').click()
  await field(page, 'Assignment or exam').fill('Fieldwork')
  await field(page, 'Points earned').fill('43')
  await field(page, 'Points possible').fill('50')
  await btn(page, 'Save').click()
  await expect(page.locator('.grade-top')).toContainText('86%')
  await page
    .locator('.side-nav')
    .getByRole('button', { name: /^Tasks/ })
    .click()
  await btn(page, 'Today').click()
  await page.locator('[aria-pressed=true].month-day').focus()
  await page.keyboard.press('ArrowDown')
  await expect(page.locator('.agenda')).toContainText('Library')
  await expect(page.locator('.month-top')).toContainText('January 2027')
  await page.reload()
  await expect(page.locator('.agenda')).toContainText('Library')
  await openMenu(page)
  await btn(page, 'Explore demo').click()
  await expect(page.locator('.home-courses')).toContainText('Data Structures')
  await openMenu(page)
  await btn(page, 'Exit demo').click()
  await expect(page.locator('.home-courses')).toContainText('Research Methods')
  await expect(page.locator('.home-courses')).not.toContainText('Data Structures')
})

test('calendar file preview, import, update and export work in a production worker', async ({ page }) => {
  const ics = `BEGIN:VCALENDAR
VERSION:2.0
BEGIN:VEVENT
UID:assignment-8
SUMMARY:Report [Research Methods]
DESCRIPTION:Semester report
URL:https://cool.ntu.edu.tw/courses/101/assignments/8
DTSTART:20261230T155900Z
END:VEVENT
BEGIN:VEVENT
UID:lecture-5
SUMMARY:Methods lecture [Research Methods]
DTSTART;TZID=Asia/Taipei:20261230T131000
DTEND;TZID=Asia/Taipei:20261230T150000
URL:https://cool.ntu.edu.tw/courses/101
LOCATION:Lecture hall
END:VEVENT
END:VCALENDAR`
  const choose = (text) =>
    page
      .locator('dialog input[type=file]')
      .setInputFiles({ name: 'test.ics', mimeType: 'text/calendar', buffer: Buffer.from(text) })
  await openMenu(page)
  await btn(page, 'Import calendar').click()
  await choose('not a valid file')
  await expect(page.getByRole('alert')).toBeVisible()
  await choose(ics)
  await expect(page.locator('.preview-summary')).toHaveText('1 course · 1 task · 1 event')
  await btn(dialog(page), 'Import calendar').click()
  await expect(page.locator('.home-courses .course-content')).toHaveCount(1)
  await expect(row(page, 'Report')).toContainText('23:59')
  await row(page, 'Report').getByRole('button').click()
  await expect(dialog(page).getByRole('link')).toHaveAttribute(
    'href',
    'https://cool.ntu.edu.tw/courses/101/assignments/8',
  )
  await btn(page, 'Close').click()
  await openMenu(page)
  await btn(page, 'Import calendar').click()
  await choose(ics.replace('T155900Z', 'T140000Z'))
  await btn(dialog(page), 'Import calendar').click()
  await expect(page.locator('.task-row')).toHaveCount(1)
  await expect(row(page, 'Report')).toContainText('22:00')
  await page
    .locator('.side-nav')
    .getByRole('button', { name: /^Tasks/ })
    .click()
  await btn(page, 'Today').click()
  await expect(page.locator('.agenda')).toContainText('Lecture hall')
  const [download] = await Promise.all([
    page.waitForEvent('download'),
    btn(page, 'Export calendar').click(),
  ])
  expect(download.suggestedFilename()).toBe('NTU-COOL.ics')
  const content = await download.createReadStream()
  let data = ''
  for await (const chunk of content) data += chunk
  expect(data).toContain('DTSTART:20261230T140000Z')
  expect(data).toContain('UID:assignment-8')
})

test('mobile Chinese navigation and language setting persist', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await openMenu(page)
  await btn(page, '繁體中文').click()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('heading', { level: 1 })).toContainText('早安')
  await page.reload()
  await expect(page.locator('html')).toHaveAttribute('lang', 'zh-Hant')
  await btn(page.locator('.mobile-nav'), '成績').click()
  await expect(page.getByRole('heading', { name: '成績總覽' })).toBeVisible()
  await btn(page.locator('.mobile-nav'), '待辦').click()
  await btn(page, '新增待辦事項').click()
  await field(page, '待辦事項名稱').fill('小組報告')
  await field(page, '設定截止日期').uncheck()
  await btn(page, '儲存').click()
  await expect(row(page, '小組報告')).toBeVisible()
  await btn(page.locator('.mobile-nav'), '首頁').click()
  await page.getByRole('button', { name: /搜尋課程/ }).click()
  await dialog(page).getByRole('combobox').fill('小組報告')
  await expect(dialog(page).getByRole('option').first()).toContainText('小組報告')
  await page.keyboard.press('Enter')
  await expect(dialog(page)).toContainText('無截止日期')
})

test('offline restart serves the app shell and only caches public static files', async ({
  page,
  context,
}) => {
  await page.evaluate(() => navigator.serviceWorker.ready)
  await page.waitForFunction(() => !!navigator.serviceWorker.controller)
  const urls = await page.evaluate(async () => {
    const names = await caches.keys()
    return (await (await caches.open(names[0])).keys()).map((req) => new URL(req.url).pathname)
  })
  expect(urls).toContain('/campus.png')
  expect(urls.every((path) => !path.startsWith('/api'))).toBe(true)
  await context.setOffline(true)
  await page.reload()
  await expect(page.locator('.notice')).toContainText('Offline')
  await btn(page, 'Add task').click()
  await field(page, 'Task name').fill('Offline task')
  await btn(page, 'Save').click()
  await page.reload()
  await expect(row(page, 'Offline task')).toBeVisible()
})

test('Past starts newest first and remembers its own sort direction', async ({ page }) => {
  await btn(page, 'View all tasks').click()
  await btn(page, 'Past').click()
  await expect(page.locator('.task-row').first()).toContainText('HW 2')
  await btn(page, 'Latest first').click()
  await expect(page.locator('.task-row').first()).toContainText('Problem Set 3')
  await page.getByRole('button', { name: /^Completed/ }).click()
  await expect(page.locator('.task-row').first()).toContainText('HW 2')
  await page.reload()
  await btn(page, 'Past').click()
  await expect(page.locator('.task-row').first()).toContainText('Problem Set 3')
  await field(page, 'Filter by course').selectOption('ds')
  await expect(page.locator('.task-row')).toHaveCount(1)
})

test('course cards support a held drag, keyboard moves and reset without pin changes', async ({ page }) => {
  await page.goto('/#/courses')
  const cards = page.locator('.big-grid .course-card')
  const original = cards.first()
  await expect(original).toContainText('Data Structures')
  const from = await cards.nth(3).boundingBox()
  const to = await original.boundingBox()
  await page.mouse.move(from.x + 40, from.y + 35)
  await page.mouse.down()
  await expect(cards.nth(3)).toHaveClass(/lifted/)
  await page.mouse.move(to.x + 50, to.y + 30, { steps: 6 })
  await expect(original).toHaveClass(/destination/)
  await page.mouse.up()
  await expect(original).toContainText('Interaction Design')
  await expect(original.locator('.favorite')).toHaveAttribute('aria-pressed', 'false')
  await page.reload()
  await expect(original).toContainText('Interaction Design')
  await original.locator('.course-content').press('Alt+ArrowDown')
  await expect(original).toContainText('Data Structures')
  await btn(page, 'Reset order').click()
  await expect(cards.nth(3)).toContainText('Interaction Design')
  await original.locator('.course-content').click()
  await expect(page).toHaveURL(/course\/ds$/)
})

test('combined week and month share open and undated tasks without duplicate events', async ({ page }) => {
  await btn(page, 'Add task').click()
  await field(page, 'Task name').fill('Independent reading')
  await field(page, 'Set a deadline').uncheck()
  await btn(page, 'Save').click()
  await btn(page, 'View all tasks').click()
  const count = await page.locator('.task-row').count()
  await expect(page.locator('.month-day')).toHaveCount(7)
  await expect(page.locator('.month-day[aria-current="date"] .due-count')).toBeVisible()
  await expect(page.locator('.month-day[aria-current="date"] .event-mark')).toBeVisible()
  await expect(page.locator('.task-section')).not.toHaveCount(0)
  await expect(page.getByRole('heading', { name: 'No due date' })).toBeVisible()
  await row(page, 'Independent reading').getByRole('checkbox').click()
  await expect(page.locator('.task-row')).toHaveCount(count - 1)
  await page.getByRole('button', { name: /Expand calendar/ }).click()
  await expect(page.locator('.month-day')).toHaveCount(35)
  await btn(page, 'Today').click()
  await expect(page.locator('.agenda .task-row')).not.toHaveCount(0)
  await expect(page.locator('.agenda')).not.toContainText('Independent reading')
  await expect(page.locator('.side-nav [aria-current=page]')).toContainText('Tasks')
  await btn(page, 'All dates').click()
  await expect(page.locator('.task-row')).toHaveCount(count - 1)
  await page.reload()
  await expect(page.locator('.task-row')).toHaveCount(count - 1)
  const download = page.waitForEvent('download')
  await btn(page, 'Export to-dos (.ics)').click()
  expect((await download).suggestedFilename()).toBe('NTU-One-Todos.ics')
})

test('undated tasks accept a marked planner date and can be restored', async ({ page }) => {
  await btn(page, 'Add task').click()
  await field(page, 'Task name').fill('Reading without a deadline')
  await field(page, 'Set a deadline').uncheck()
  await btn(page, 'Save').click()
  await btn(page, 'View all tasks').click()
  const item = row(page, 'Reading without a deadline')
  await item.getByRole('button').click()
  await btn(page, 'Edit task').click()
  await field(page, 'Set a deadline').check()
  await field(page, 'Due date').fill('2026-12-31')
  await field(page, 'Time (Taipei)').fill('11:02')
  await btn(page, 'Save').click()
  await expect(dialog(page)).toContainText('Original date · No due date')
  await expect(item).toContainText('Personal deadline')
  await btn(page, 'Edit task').click()
  await btn(page, 'Restore original date').click()
  await btn(page, 'Save').click()
  await expect(dialog(page)).not.toContainText('Personal deadline')
  await expect(item).toContainText('No due date')
})

test('old settings links open the one account menu with planner and backup controls', async ({ page }) => {
  await page.goto('/?auth=failed#/settings')
  await expect(dialog(page)).toContainText('Sign-in was cancelled')
  await expect(page).toHaveURL(/#\/dashboard$/)
  await expect(btn(page, 'Settings')).toHaveCount(0)
  await btn(page, 'Exit demo').click()
  await openMenu(page)
  await field(page, 'Display name').fill('Student B')
  await btn(dialog(page), 'Save').click()
  await expect(dialog(page).getByRole('heading', { name: 'Student B' })).toBeVisible()
  await btn(page, 'Restore backup').click()
  await expect(dialog(page).locator('input[type=file]')).toHaveCount(1)
  await page.keyboard.press('Escape')
  await expect(field(page, 'Display name')).toHaveValue('Student B')
  await btn(page, 'Close').click()
  await page.reload()
  await expect(page.locator('.profile-copy')).toContainText('Student B')
})

test.describe('Touch course grid', () => {
  test.use({ hasTouch: true, viewport: { width: 375, height: 740 } })
  test('a deliberate hold moves a card while a swipe still scrolls', async ({ page, browserName }) => {
    test.skip(browserName !== 'chromium', 'The multi-step touch gesture uses Chromium input events.')
    await page.goto('/#/courses')
    const cards = page.locator('.big-grid .course-card')
    await expect(cards.first()).toContainText('Data Structures')
    await page.evaluate(() => document.fonts.ready)
    const session = await page.context().newCDPSession(page)
    const touch = (type, x, y) =>
      session.send('Input.dispatchTouchEvent', {
        type,
        touchPoints: x === undefined ? [] : [{ x, y, id: 0 }],
      })
    const from = await cards.nth(1).boundingBox()
    const to = await cards.first().boundingBox()
    await touch('touchStart', from.x + 45, from.y + 55)
    await expect(cards.nth(1)).toHaveClass(/lifted/)
    await touch('touchMove', to.x + 45, to.y + 55)
    await expect(cards.first()).toHaveClass(/destination/)
    await touch('touchEnd')
    await expect(cards.first()).toContainText('Linear Algebra')
    await btn(page, 'Reset order').tap()
    await expect(cards.first()).toContainText('Data Structures')
    await touch('touchStart', from.x + 45, from.y + 55)
    for (let i = 1; i <= 6; i++) await touch('touchMove', from.x + 45, from.y + 55 - i * 22)
    await touch('touchEnd')
    await expect.poll(() => page.evaluate(() => window.scrollY)).toBeGreaterThan(0)
    await expect(cards.first()).toContainText('Data Structures')
  })
})

test('imported to-dos without dates keep personal deadlines when the calendar is refreshed', async ({
  page,
}) => {
  async function addCalendar(due = '') {
    await openMenu(page)
    await btn(page, 'Import calendar').click()
    const lines = [
      'BEGIN:VCALENDAR',
      'VERSION:2.0',
      'BEGIN:VTODO',
      'UID:chapter',
      'SUMMARY:Read chapter 2 [History]',
      due,
      'END:VTODO',
      'END:VCALENDAR',
    ]
    await page.locator('dialog input[type=file]').setInputFiles({
      name: 'reading.ics',
      mimeType: 'text/calendar',
      buffer: Buffer.from(lines.filter(Boolean).join('\r\n') + '\r\n'),
    })
    await expect(page.locator('.preview-summary')).toContainText('1 task')
    if (!due) await expect(page.locator('.preview-list')).toContainText('No due date')
    await btn(dialog(page), 'Import calendar').click()
    await expect(dialog(page)).toHaveCount(0)
  }
  await addCalendar()
  const reading = row(page, 'Read chapter 2')
  await expect(reading).toContainText('No due date')
  await reading.getByRole('button').click()
  await btn(page, 'Edit task').click()
  await field(page, 'Set a deadline').check()
  await field(page, 'Time (Taipei)').fill('19:25')
  await btn(page, 'Save').click()
  await btn(page, 'Close').click()
  await addCalendar('DUE:20270103T080000Z')
  await expect(reading).toHaveCount(1)
  await expect(reading).toContainText('19:25')
  await expect(reading).toContainText('Personal deadline')
  await reading.getByRole('button').click()
  await expect(dialog(page)).toContainText('Original date · 2027-01-03 16:00')
})
