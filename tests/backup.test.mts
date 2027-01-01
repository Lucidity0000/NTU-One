import assert from 'node:assert/strict'
import { test } from 'node:test'
import { makeBackup, readBackup } from '../src/lib/backup.ts'
import { emptyBoard } from '../src/lib/model.ts'
import { parseCalendar } from '../src/lib/import.ts'
import { mergeCalendar } from '../src/lib/calendar.ts'

const now = new Date('2026-12-29T18:11:00Z')
function planner() {
  const board = mergeCalendar(
    emptyBoard(),
    parseCalendar(`BEGIN:VCALENDAR
VERSION:2.0
BEGIN:VEVENT
UID:assignment-100
SUMMARY:模型報告 [城市規劃]
URL:https://cool.ntu.edu.tw/courses/211/assignments/100
DTSTART:20261231T155900Z
END:VEVENT
END:VCALENDAR`),
  )
  const course = board.courses[0]
  course.notes = 'Private course note'
  board.tasks[0].memo = 'Remember to include my appendix.'
  board.tasks[0].done = true
  board.tasks.push({ id: 'a', title: 'Buy stationery', courseId: '', body: '', done: false, due: '' })
  board.events.push({
    id: 'e',
    title: 'Lab',
    courseId: course.id,
    room: 'Room 8',
    body: '',
    start: '2027-02-09T13:00',
    end: '2027-02-09T15:00',
    weeklyUntil: '2027-06-12',
  })
  board.grades.push({
    id: 'g',
    title: 'Midterm',
    courseId: course.id,
    score: 45,
    total: 48,
    date: '2026-12-15',
  })
  return board
}

test('portable backup preserves personal notes, grades, undated tasks, calendar IDs and class times', () => {
  const board = planner()
  board.courses[0].cardPosition = 0
  board.tasks[0].sourceDue = ''
  const saved = makeBackup(board, now)
  assert.equal(JSON.parse(saved).saved, '2026-12-30T02:11')
  assert.deepEqual(readBackup(saved).board, board)
  assert.equal('profile' in JSON.parse(saved), false)
})

test('restore rejects incomplete, malformed, foreign or unsafe data', () => {
  assert.throws(() => readBackup('a'))
  assert.throws(() => readBackup(makeBackup(emptyBoard())))
  for (const change of [
    (b: any) => {
      b.format = 'another app'
    },
    (b: any) => {
      b.events[0].start = '2026-02-30T00:00'
    },
    (b: any) => {
      b.tasks[0].due = '2026-02-05T25:00'
    },
    (b: any) => {
      b.tasks[0].sourceDue = '2027-03-34T13:00'
    },
    (b: any) => {
      b.courses[0].cardPosition = -1
    },
    (b: any) => {
      b.courses[0].cardPosition = 0.5
    },
    (b: any) => {
      b.tasks[0].source = 'cool'
    },
    (b: any) => {
      b.courses[0].cover = 'unknown'
    },
    (b: any) => {
      b.courses[0].url = 'https://example.org/'
    },
    (b: any) => {
      b.tasks[0].memo = []
    },
    (b: any) => {
      b.grades[0].total = 0
    },
    (b: any) => {
      b.courses = []
    },
    (b: any) => {
      b.tasks.push(b.tasks[0])
    },
  ]) {
    const backup = JSON.parse(makeBackup(planner(), now))
    change(backup)
    assert.throws(() => readBackup(JSON.stringify(backup)))
  }
})
