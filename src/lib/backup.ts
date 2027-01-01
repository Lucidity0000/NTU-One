import { covers, safeLink } from './model.ts'
import type { Board, Item, Detail } from './model.ts'
import { dayDate, dayKey, dayOf, taipeiTime } from './time.ts'

const format = 'ntu-cool-personal-v1'
// A browser storage area of 5 million characters can take up to 15 MB in UTF-8.
export const backupLimit = 16_000_000

function check(test: unknown): asserts test {
  if (!test) throw new Error('Invalid personal planner backup')
}

function someText(value: unknown) {
  return typeof value === 'string' && value.trim().length > 0
}
function optionalText(value: unknown) {
  return value === undefined || typeof value === 'string'
}
function day(value: string) {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false
  const date = dayDate(value)
  return value >= '1900-01-01' && value <= '2200-12-31' && Number.isFinite(+date) && dayKey(date) === value
}
function moment(value: string) {
  return (
    typeof value === 'string' &&
    /T([01]\d|2[0-3]):[0-5]\d$/.test(value) &&
    value.length === 16 &&
    day(dayOf(value))
  )
}

export function makeBackup(board: Board, now = new Date()) {
  // Only the personal planner has a backup action. No profile, login state or API data.
  const { courses, tasks, events, grades } = board
  return JSON.stringify({ format, saved: taipeiTime(now), courses, tasks, events, grades })
}

export function readBackup(text: string) {
  check(text.length <= backupLimit)
  const raw = JSON.parse(text)
  check(raw && raw.format === format && moment(raw.saved))
  const { courses, tasks, events, grades }: Board = raw
  const saved: string = raw.saved
  const ids = new Set<string>()
  for (const list of [courses, tasks, events, grades]) {
    check(Array.isArray(list) && list.length <= 25000)
    for (const item of list) {
      check(item && someText(item.id) && !ids.has(item.id))
      ids.add(item.id)
      check(someText(item.title) && optionalText(item.titleZh))
      check(!item.source || item.source === 'calendar' || item.source === 'local')
      check(optionalText(item.url) && (!item.url || safeLink(item.url)))
    }
  }
  check(ids.size > 0)
  const courseIds = new Set(courses.map((c) => c.id))
  function belongingToCourse(item: Item & { courseId: string }) {
    check(item.courseId === '' || courseIds.has(item.courseId))
  }
  function detail(item: Detail) {
    belongingToCourse(item)
    check(typeof item.body === 'string' && optionalText(item.bodyZh))
  }
  for (const c of courses) {
    check(!/[/?#\s]/.test(c.id) && someText(c.code) && typeof c.teacher === 'string')
    check(optionalText(c.teacherZh) && optionalText(c.notes) && optionalText(c.notesZh))
    check(covers.includes(c.cover) && typeof c.pinned === 'boolean')
    if (c.cardPosition !== undefined)
      check(Number.isInteger(c.cardPosition) && c.cardPosition >= 0 && c.cardPosition < 25000)
  }
  for (const task of tasks) {
    detail(task)
    check(task.due === '' || moment(task.due))
    if (task.sourceDue !== undefined) check(task.sourceDue === '' || moment(task.sourceDue))
    check(typeof task.done === 'boolean' && optionalText(task.memo))
    check(task.submitted === undefined && task.points === undefined)
  }
  for (const ev of events) {
    detail(ev)
    check(moment(ev.start) && moment(ev.end) && ev.end >= ev.start)
    check(typeof ev.room === 'string' && optionalText(ev.roomZh))
    check(ev.allDay === undefined || typeof ev.allDay === 'boolean')
    check(ev.weeklyUntil === undefined || (day(ev.weeklyUntil) && ev.weeklyUntil >= dayOf(ev.start)))
  }
  for (const grade of grades) {
    check(courseIds.has(grade.courseId) && day(grade.date))
    check(Number.isFinite(grade.score) && grade.score >= 0 && grade.score <= 1000000)
    check(Number.isFinite(grade.total) && grade.total >= 0.01 && grade.total <= 1000000)
  }
  const board: Board = { courses, tasks, events, grades, announcements: [] }
  return { board, saved }
}
