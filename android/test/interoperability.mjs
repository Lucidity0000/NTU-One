import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import assert from 'node:assert/strict'
import { readBackup } from '../../src/lib/backup.ts'
import { parseCalendar } from '../../src/lib/import.ts'
const data = (extension) => readFileSync(join(process.argv[2], 'native.' + extension), 'utf8')
const { board } = readBackup(data('json'))
const ics = data('ics')
const calendar = parseCalendar(ics, '2026-12-30')
for (const value of [board, calendar]) {
  assert.equal(value.courses.length, 1)
  assert.equal(value.tasks.length, 2)
  assert.equal(value.events.length, 3)
  assert.equal(value.tasks[0].title, 'HW 1, part A')
  assert.equal(value.tasks[0].done, true)
  assert.equal(value.tasks[0].due, '2026-12-31T23:10')
}
assert.equal(board.tasks[0].memo, 'Private test')
assert.equal(board.courses[0].cardPosition, 0)
assert.equal(board.tasks[1].sourceDue, '2027-01-09T23:59')
assert.equal(board.tasks[1].due, '2027-01-04T11:15')
assert.equal(ics.includes('Private test'), false)
console.log('The web edition read the native calendar and backup successfully.')
