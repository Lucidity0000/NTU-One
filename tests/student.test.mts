import assert from 'node:assert/strict'
import { test } from 'node:test'
import {
  byDeadline,
  dayOf,
  eventsOn,
  monthDays,
  moveDay,
  moveMonth,
  relativeDay,
  taipeiTime,
  taskSort,
  week,
} from '../src/lib/time.ts'
import {
  courseCards,
  deleteCourse,
  emptyBoard,
  mergeLive,
  moveCourse,
  planDue,
  safeLink,
} from '../src/lib/model.ts'
import { sampleBoard } from '../src/lib/sample.ts'
import { makeCalendar, mergeCalendar } from '../src/lib/calendar.ts'
import { parseCalendar } from '../src/lib/import.ts'

const now = new Date('2026-12-29T18:11:00Z')
const today = '2026-12-30'

test('Taipei days and year and month boundaries work outside Taiwan', () => {
  assert.equal(taipeiTime(now), '2026-12-30T02:11')
  assert.equal(taipeiTime(new Date('2026-12-31T16:00:00Z')), '2027-01-01T00:00')
  assert.equal(moveDay('2028-02-28', 1), '2028-02-29')
  assert.equal(moveMonth('2028-03-31', -1), '2028-02-29')
  assert.equal(moveMonth('2026-12-31', 1), '2027-01-31')
  assert.equal(week('2027-01-03')[0], '2026-12-28')
  assert.equal(monthDays('2026-12-31').length, 35)
  assert.equal(relativeDay('2027-01-01', '2026-12-31', 'zh'), '明天')
})

test('sample meetings repeat on the same weekday through the final date only', () => {
  const data = sampleBoard(now)
  assert.equal(eventsOn(data.events, today).length, 2)
  assert.equal(eventsOn(data.events, moveDay(today, 56)).length, 2)
  assert.equal(eventsOn(data.events, moveDay(today, 63)).length, 0)
  assert.equal(eventsOn(data.events, moveDay(today, -21)).length, 0)
  assert.equal(eventsOn(data.events, moveDay(today, 7))[0].start, '2027-01-06T09:10')
})

test('done and undated items sort behind dated tasks and course deletion is scoped', () => {
  const board = sampleBoard(now)
  const sorted = [...board.tasks, { ...board.tasks[0], due: '', id: 'undated' }].sort(taskSort)
  assert.equal(sorted[0].id, 'hw3')
  assert.equal(sorted[5].id, 'undated')
  const remaining = deleteCourse(board, 'ds')
  for (const list of [remaining.tasks, remaining.announcements, remaining.events, remaining.grades]) {
    assert.ok(list.every((item) => item.courseId !== 'ds'))
    assert.ok(list.some((item) => item.courseId === 'la'))
  }
  assert.equal(board.courses.length, 6)
})

test('only HTTPS links on the NTU COOL domain are allowed for imported data', () => {
  assert.equal(safeLink('https://cool.ntu.edu.tw/courses/500'), 'https://cool.ntu.edu.tw/courses/500')
  for (const value of [
    'https://cool.ntu.edu.tw.evil.test',
    'https://cool.ntu.edu.tw:8443/',
    'http://cool.ntu.edu.tw',
    'https://user@cool.ntu.edu.tw',
    'javascript:alert(1)',
    '//example.com',
  ]) {
    assert.equal(safeLink(value), '')
  }
})

test('live refresh keeps planner annotations, favorites, and local additions', () => {
  const before = sampleBoard(now)
  for (const type of Object.values(before)) for (const item of type) item.source = 'cool'
  const fresh = structuredClone(before)
  before.announcements[0].saved = true
  before.announcements[0].read = true
  before.courses[0].pinned = false
  before.tasks[0].done = true
  before.tasks[0].memo = 'Remember'
  before.tasks.push({ ...before.tasks[2], id: 'added', source: 'local' })
  fresh.tasks[0].title = 'Updated'
  const result = mergeLive(before, fresh)
  assert.equal(result.announcements[0].saved, true)
  assert.equal(result.announcements[0].read, true)
  assert.equal(result.courses[0].pinned, false)
  assert.equal(result.tasks[0].memo, 'Remember')
  assert.ok(result.tasks[0].done)
  assert.equal(result.tasks[0].title, 'Updated')
  assert.equal(result.tasks.at(-1)?.id, 'added')
})

function fixture(contents: string) {
  return (
    'BEGIN:VCALENDAR\r\nVERSION:2.0\r\n' +
    contents.trim().replaceAll('\n', '\r\n') +
    '\r\nEND:VCALENDAR\r\n'
  )
}
const imported = fixture(`BEGIN:VEVENT
SUMMARY:HW 1\\, part A [CSIE 1212]
DTSTART:20261231T160000Z
DTEND:20261231T160000Z
DESCRIPTION:第一行\\n第二行
UID:assignment-908
URL:https://cool.ntu.edu.tw/courses/123/assignments/908
END:VEVENT
BEGIN:VEVENT
SUMMARY:Lab [CSIE 1212]
UID:event-543
DTSTART;TZID=Asia/Taipei:20261230T131000
DTEND;TZID=Asia/Taipei:20261230T150000
URL:https://cool.ntu.edu.tw/calendar?include_contexts=course_123
RRULE:FREQ=WEEKLY;COUNT=4
EXDATE;TZID=Asia/Taipei:20270106T131000
LOCATION:Building A\\, room 100
END:VEVENT
BEGIN:VTODO
UID:meeting
SUMMARY:Write reflection
DUE;VALUE=DATE:20270109
URL:https://example.org
END:VTODO`)

test('Canvas-style deadlines, local classes, exclusions and date-only tasks import correctly', () => {
  const parsed = parseCalendar(imported, today)
  assert.equal(parsed.skipped, 0)
  assert.equal(parsed.courses.length, 1)
  assert.equal(parsed.courses[0].url, 'https://cool.ntu.edu.tw/courses/123')
  assert.equal(parsed.tasks.length, 2)
  assert.equal(parsed.tasks[0].title, 'HW 1, part A')
  assert.equal(parsed.tasks[0].body, '第一行\n第二行')
  assert.equal(parsed.tasks[0].due, '2027-01-01T00:00')
  assert.equal(parsed.tasks[1].due, '2027-01-09T23:59')
  assert.equal(parsed.tasks[1].url, '')
  assert.equal(parsed.events.length, 3)
  assert.equal(parsed.events[0].room, 'Building A, room 100')
  assert.equal(parsed.events[1].start, '2027-01-13T13:10')
  assert.equal(parsed.events[1].end, '2027-01-13T15:00')
})
test('reimport updates instead of duplicating and preserves the user’s private notes', () => {
  const before = mergeCalendar(emptyBoard(), parseCalendar(imported, today))
  before.tasks[0].done = true
  before.tasks[0].memo = 'Only on this device.'
  const after = mergeCalendar(
    before,
    parseCalendar(imported.replaceAll('20261231T160000Z', '20261231T151000Z'), today),
  )
  assert.equal(after.tasks.length, 2)
  assert.equal(after.tasks[0].due, '2026-12-31T23:10')
  assert.equal(after.tasks[0].memo, before.tasks[0].memo)
  assert.equal(after.events.length, 3)
  assert.equal(after.courses.length, 1)
  assert.equal(after.tasks[0].done, true)
})

test('calendar export folds Unicode safely, escapes lines and excludes private notes', () => {
  const data = sampleBoard(now)
  data.tasks[0].memo = 'Only on this device.'
  data.tasks[0].titleZh = '中文，測試;'.repeat(17)
  const text = makeCalendar(data, 'zh', now)
  assert.ok(text.split('\r\n').every((line) => Buffer.byteLength(line) <= 75))
  assert.ok(!text.includes(data.tasks[0].memo))
  const result = parseCalendar(text, today)
  assert.equal(result.tasks[0].title, data.tasks[0].titleZh)
  assert.equal(result.tasks[0].due, data.tasks[0].due)
  assert.equal(result.tasks.length, data.tasks.length)
  assert.equal(result.skipped, 0)
  assert.equal(result.events.length, 72)
  assert.equal(result.events[0].start, data.events[0].start)
  assert.equal(result.courses.length, 6)
})

test('multiple-day calendar entries use exclusive end dates', () => {
  const cal = fixture(`BEGIN:VEVENT
UID:break
SUMMARY:Break
DTSTART;VALUE=DATE:20261231
DTEND;VALUE=DATE:20270103
END:VEVENT`)
  const data = mergeCalendar(emptyBoard(), parseCalendar(cal, today))
  assert.equal(eventsOn(data.events, '2027-01-02').length, 1)
  assert.equal(eventsOn(data.events, '2027-01-03').length, 0)
  const roundTrip = parseCalendar(makeCalendar(data, 'en', now), today)
  assert.equal(dayOf(roundTrip.events[0].end), '2027-01-03')
})

test('named zones, badly formed files, and high-frequency rules have safe behavior', () => {
  assert.throws(() => parseCalendar('not a calendar', today))
  assert.throws(() => parseCalendar('x'.repeat(2000001), today))
  const calendar = fixture(`BEGIN:VEVENT
UID:abroad
SUMMARY:Call
DTSTART;TZID=America/New_York:20261230T110000
END:VEVENT
BEGIN:VEVENT
UID:skip
SUMMARY:Every second
DTSTART:20261231T160000Z
RRULE:FREQ=SECONDLY;COUNT=100
END:VEVENT`)
  const parsed = parseCalendar(calendar, today)
  assert.equal(parsed.events[0].start, '2026-12-31T00:00')
  assert.equal(parsed.events.length, 1)
  assert.equal(parsed.skipped, 1)
})

test('calendar import recognizes the same course with and without an official link', () => {
  const parsed = parseCalendar(
    imported.replace('URL:https://cool.ntu.edu.tw/calendar?include_contexts=course_123', ''),
    today,
  )
  assert.equal(parsed.courses.length, 1)
  const existing = {
    ...emptyBoard(),
    courses: [{ ...parsed.courses[0], id: 'manual-course', title: 'My course', source: 'local' as const }],
  }
  const updated = mergeCalendar(existing, parsed)
  assert.equal(updated.courses.length, 1)
  assert.equal(updated.courses[0].title, 'My course')
  assert.equal(updated.events[0].courseId, 'manual-course')
  assert.equal(updated.tasks[0].courseId, 'manual-course')
})

test('partial live reads retain earlier entries until the next full sync', () => {
  const before = sampleBoard(now)
  const retained = { ...before.tasks[0], source: 'cool' as const }
  const stored = { ...emptyBoard(), tasks: [retained] }
  assert.equal(mergeLive(stored, emptyBoard(), true).tasks.length, 1)
  assert.equal(mergeLive(stored, emptyBoard()).tasks.length, 0)
})

test('personal dates keep the latest source deadline and stay sortable', () => {
  const before = sampleBoard(now)
  const live = sampleBoard(now)
  before.tasks.forEach((task) => {
    task.source = 'cool'
  })
  const due = '2026-12-31T11:50'
  before.tasks[0] = planDue({ ...before.tasks[0], due: '' }, due)
  assert.equal(before.tasks[0].sourceDue, '')
  live.tasks[0].due = '2026-12-30T17:01'
  const refreshed = mergeLive(before, live)
  const planned = refreshed.tasks[0]
  assert.equal(planned.due, due)
  assert.equal(planned.sourceDue, live.tasks[0].due)
  assert.equal(planDue(planned, planned.sourceDue).sourceDue, undefined)
  const dates = [planned, { ...planned, due: '' }, { ...planned, due: '2026-12-31T11:49', done: true }]
  assert.deepEqual(
    dates.sort(byDeadline(true)).map((t) => t.due),
    [due, '2026-12-31T11:49', ''],
  )
  assert.deepEqual(
    dates.sort(byDeadline(false)).map((t) => t.due),
    ['2026-12-31T11:49', due, ''],
  )
})

test('course order is independent of favorites, shared through refresh and extended by new courses', () => {
  const board = sampleBoard(now)
  board.courses.forEach((c) => {
    c.source = 'cool'
  })
  const first = board.courses[0]
  board.courses = moveCourse(board.courses, 'ux', first.id)
  assert.equal(courseCards(board.courses)[0].id, 'ux')
  assert.equal(courseCards(board.courses)[0].pinned, false)
  assert.equal(board.courses[0].id, first.id)
  const refreshed = mergeLive(board, sampleBoard(now))
  assert.equal(courseCards(refreshed.courses)[0].id, 'ux')
  assert.equal(courseCards([{ ...first, id: 'new' }, ...refreshed.courses]).at(-1)?.id, 'new')
})

test('an undated calendar task can be planned before the next calendar supplies its deadline', () => {
  const source = `BEGIN:VCALENDAR
VERSION:2.0
BEGIN:VTODO
UID:reading-1
SUMMARY:Read chapter 3 [Design]
END:VTODO
BEGIN:VEVENT
UID:event-2
SUMMARY:Invalid meeting
END:VEVENT
BEGIN:VTODO
UID:repeat
SUMMARY:Invalid recurrence
RRULE:FREQ=DAILY
END:VTODO
BEGIN:VTODO
UID:forced
SUMMARY:Missing time
X-COOL-KIND:EVENT
END:VTODO
BEGIN:VTODO
UID:cancelled
SUMMARY:Ignore
STATUS:CANCELLED
END:VTODO
END:VCALENDAR`
  const imported = parseCalendar(source, today)
  assert.equal(imported.tasks.length, 1)
  assert.equal(imported.skipped, 4)
  assert.equal(imported.events.length, 0)
  const before = mergeCalendar(emptyBoard(), imported)
  assert.equal(before.tasks[0].due, '')
  assert.equal(makeCalendar(before, 'en').includes('Read chapter 3'), false)
  const todoCalendar = makeCalendar(before, 'en', new Date(), true)
  assert.match(todoCalendar, /BEGIN:VTODO/)
  assert.doesNotMatch(todoCalendar, /DTSTART|BEGIN:VEVENT/)
  const copied = parseCalendar(todoCalendar, today)
  assert.equal(copied.tasks[0].due, '')
  assert.equal(copied.tasks.length, 1)
  const completed = { ...before, tasks: [{ ...before.tasks[0], done: true }] }
  assert.doesNotMatch(makeCalendar(completed, 'en', new Date(), true), /BEGIN:VTODO|BEGIN:VEVENT/)
  before.tasks[0] = planDue(before.tasks[0], '2027-01-04T18:30')
  const later = parseCalendar(
    source.replace('END:VTODO', 'DUE;TZID=America/New_York:20270103T110000\nEND:VTODO'),
    today,
  )
  const after = mergeCalendar(before, later)
  assert.equal(after.tasks[0].due, '2027-01-04T18:30')
  assert.equal(after.tasks[0].sourceDue, '2027-01-04T00:00')
  after.tasks[0] = planDue(after.tasks[0], after.tasks[0].sourceDue)
  assert.equal(mergeCalendar(after, imported).tasks[0].due, '')
})
