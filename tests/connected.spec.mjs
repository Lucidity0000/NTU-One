import { test, expect } from '@playwright/test'

const user = { id: '601', name: 'Lin' }
const course = {
  id: 'cool-c-123',
  source: 'cool',
  title: 'Research Methods',
  teacher: 'Dr. Lee',
  url: 'https://cool.ntu.edu.tw/courses/123',
  code: 'SOC 1',
  cover: 'math',
  pinned: true,
}
const assignment = {
  id: 'cool-a-412',
  courseId: course.id,
  source: 'cool',
  title: 'Draft',
  body: 'Discuss this in class.',
  due: '2027-02-01T10:00',
  done: false,
  submitted: false,
  url: course.url + '/assignments/412',
}
const data = { courses: [course], tasks: [assignment], grades: [], events: [], announcements: [] }

test('simulated connected account preserves work on partial responses, handles submission and clears on expiry', async ({
  page,
}) => {
  let state = 'initial'
  const seen = []
  await page.route('**/api/status', (r) => r.fulfill({ json: { configured: true, signedIn: true } }))
  await page.route('**/api/sync', (r) => {
    seen.push(r.request().method())
    if (state === 'expired') return r.fulfill({ status: 401, json: { error: 'expired' } })
    const tasks =
      state === 'partial'
        ? []
        : [{ ...assignment, submitted: state === 'submitted', done: state === 'submitted' }]
    return r.fulfill({ json: { user, data: { ...data, tasks }, partial: state === 'partial' } })
  })
  await page.goto('/')
  await expect(page.locator('.profile-copy')).toContainText('Connected')
  await expect(page.locator('.home-courses .course-card')).toHaveCount(1)
  await expect(page.locator('.task-row')).toContainText('Draft')
  await page.locator('.task-content').click()
  await expect(page.getByRole('link', { name: 'Open on NTU COOL' })).toHaveAttribute('href', assignment.url)
  await page.getByRole('textbox', { name: 'My notes' }).fill('Personal note')
  await page.getByRole('button', { name: 'Save note' }).click()
  await page.getByRole('button', { name: 'Edit planner deadline' }).click()
  await expect(page.getByLabel('Task name')).toHaveCount(0)
  await page.getByLabel('Due date', { exact: true }).fill('2027-01-29')
  await page.getByRole('button', { name: 'Save', exact: true }).click()
  await expect(page.getByRole('dialog')).toContainText('COOL deadline · 2027-02-01 10:00')
  await page.getByRole('button', { name: 'Close', exact: true }).click()
  state = 'partial'
  await page.getByRole('button', { name: /Account menu/ }).click()
  await page.getByRole('button', { name: 'Sync now' }).click()
  await expect(page.locator('.sync-issue')).toContainText('missing or out of date')
  await page.getByRole('button', { name: 'Dashboard' }).click()
  await expect(page.locator('.task-row')).toContainText('Draft')
  state = 'submitted'
  await page.getByRole('button', { name: 'Try again' }).click()
  await expect(page.locator('.sync-issue')).toHaveCount(0)
  await page.getByRole('button', { name: 'View all tasks' }).click()
  await page.getByRole('button', { name: /Completed/ }).click()
  await expect(page.getByRole('checkbox', { name: 'Draft' })).toBeDisabled()
  await page.locator('.task-content').click()
  await expect(page.getByRole('textbox', { name: 'My notes' })).toHaveValue('Personal note')
  await expect(page.getByRole('dialog')).toContainText('Personal deadline')
  await page.getByRole('button', { name: 'Close', exact: true }).click()
  expect(await page.evaluate(() => JSON.stringify(localStorage))).not.toContain('Personal note')
  state = 'expired'
  await page.getByRole('button', { name: /Account menu/ }).click()
  await page.getByRole('button', { name: 'Sync now' }).click()
  await expect(page.getByRole('link', { name: 'Connect NTU COOL' })).toBeVisible()
  await expect(page.getByRole('dialog')).toContainText('Personal · This browser')
  await expect(page.getByRole('button', { name: 'Restore backup' })).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(page.locator('.profile-copy')).toContainText('Personal planner')
  expect(await page.evaluate(() => JSON.stringify(sessionStorage))).not.toContain('Personal note')
  expect(seen).toEqual(['GET', 'GET', 'GET', 'GET'])
})
