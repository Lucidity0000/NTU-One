import { test, expect } from '@playwright/test'

const button = (surface, name) => surface.getByRole('button', { name, exact: true })
const row = (page) => page.locator('.task-row')
const openPersonal = async (page) => {
  await page.goto('/')
  await page.getByRole('button', { name: /Account menu/ }).click()
  await button(page, 'Use personal planner').click()
}
async function add(page, title) {
  await button(page, 'Add task').click()
  await page.getByLabel('Task name').fill(title)
  await button(page, 'Save').click()
}
test('personal backups work across devices, require confirmation, and leave the old copy intact when storage fails', async ({
  page,
  browser,
}) => {
  test.setTimeout(90000)
  await openPersonal(page)
  await add(page, 'Exam notes')
  await row(page).getByRole('button').click()
  await page.getByLabel('My notes').fill('Redo question 7')
  await button(page, 'Save note').click()
  await button(page, 'Close').click()
  await page.getByRole('button', { name: /Account menu/ }).click()
  const [download] = await Promise.all([
    page.waitForEvent('download'),
    button(page, 'Download backup').click(),
  ])
  const file = await download.path()
  expect(download.suggestedFilename()).toMatch(/^NTU-COOL-[\d-]+\.json$/)

  const mobile = await browser.newPage({ viewport: { width: 360, height: 750 } })
  try {
    await openPersonal(mobile)
    await add(mobile, 'Existing task')
    await mobile.getByRole('button', { name: /Account menu/ }).click()
    await button(mobile, 'Restore backup').click()
    const select = mobile.locator('dialog input[type=file]')
    await select.setInputFiles({
      name: 'invalid.json',
      mimeType: 'application/json',
      buffer: Buffer.from('{"bad": true}'),
    })
    await expect(mobile.getByRole('alert')).toBeVisible()
    await expect(button(mobile, 'Replace planner')).toBeDisabled()
    await select.setInputFiles(file)
    await expect(mobile.getByRole('dialog')).toContainText('replace your current personal planner')
    await button(mobile, 'Cancel').click()
    await expect(button(mobile, 'Restore backup')).toBeVisible()
    await button(mobile, 'Close').click()
    await expect(row(mobile)).toContainText('Existing task')
    await mobile.getByRole('button', { name: /Account menu/ }).click()
    await button(mobile, 'Restore backup').click()
    await select.setInputFiles(file)
    await mobile.evaluate(() => {
      const save = Storage.prototype.setItem
      Storage.prototype.setItem = function (key, value) {
        Storage.prototype.setItem = save
        if (key === 'cool-v1:personal') throw new DOMException('No room', 'QuotaExceededError')
        return save.call(this, key, value)
      }
    })
    await button(mobile, 'Replace planner').click()
    await expect(mobile.getByRole('alert')).toContainText('unchanged')
    expect(
      await mobile.evaluate(() => JSON.parse(localStorage.getItem('cool-v1:personal')).tasks[0].title),
    ).toBe('Existing task')
    await button(mobile, 'Replace planner').click()
    await expect(row(mobile)).toHaveCount(1)
    await expect(row(mobile)).toContainText('Exam notes')
    await mobile.reload()
    await row(mobile).getByRole('button').click()
    await expect(mobile.getByLabel('My notes')).toHaveValue('Redo question 7')
  } finally {
    await mobile.close()
  }
})

test('a second tab sees new tasks and completion without overwriting the planner', async ({
  page,
  context,
}) => {
  await openPersonal(page)
  await expect(button(page, 'Add course')).toBeVisible()
  const other = await context.newPage()
  await other.goto('/')
  await expect(button(other, 'Add course')).toBeVisible()
  await add(page, 'Course materials')
  await expect(row(other)).toContainText('Course materials')
  await add(other, 'Practice exam')
  await expect(row(page)).toHaveCount(2)
  await row(page).filter({ hasText: 'Course materials' }).getByRole('checkbox').click()
  await expect(row(other)).toHaveCount(1)
  await expect(row(other)).toContainText('Practice exam')
  await other.close()
})
