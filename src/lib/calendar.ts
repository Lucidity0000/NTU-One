import { downloadFile } from './download.ts'
import type { CalendarData } from './import.ts'
import { covers, courseRoot, itemName, refreshTask, safeLink } from './model.ts'
import type { Board, EventItem, Language, Task } from './model.ts'
import { dayOf, moveDay } from './time.ts'

const encodeText = (s: string) =>
  s
    .replaceAll('\\', '\\\\')
    .replaceAll(';', '\\;')
    .replaceAll(',', '\\,')
    .replace(/\r\n|\r|\n/g, '\\n')
const compactDate = (day: string) => dayOf(day).replaceAll('-', '')
const utcTime = (date: Date) =>
  date.toISOString().slice(0, 19).replaceAll('-', '').replaceAll(':', '') + 'Z'
const stamp = (time: string) => utcTime(new Date(time + ':00+08:00'))

// RFC 5545 folds lines at 75 octets. A continuation space counts toward that limit.
function foldLine(text: string) {
  const encoder = new TextEncoder()
  let output = '',
    size = 0
  for (const ch of text) {
    const bytes = encoder.encode(ch).length
    if (size + bytes > 75) {
      output += '\r\n '
      size = 1
    }
    output += ch
    size += bytes
  }
  return output
}

export function makeCalendar(board: Board, lang: Language, now = new Date(), todosOnly = false) {
  const stampNow = utcTime(now)
  const lines = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//NTU COOL Companion//Student Planner//EN',
    'CALSCALE:GREGORIAN',
    'X-WR-CALNAME:NTU COOL',
  ]
  const courses = new Map(board.courses.map((c) => [c.id, c]))
  function add(item: Task | EventItem) {
    const course = courses.get(item.courseId)
    const suffix = course ? ' [' + itemName(course, lang) + ']' : ''
    const task = 'due' in item
    const component = task && !item.due ? 'VTODO' : 'VEVENT'
    const uid =
      item.source === 'calendar' && item.id.startsWith('ics:')
        ? item.id.slice(4)
        : item.id + '@cool-companion.local'
    lines.push(
      'BEGIN:' + component,
      'UID:' + encodeText(uid),
      'DTSTAMP:' + stampNow,
      'SUMMARY:' + encodeText(itemName(item, lang) + suffix),
    )
    if (course)
      lines.push(
        'X-COOL-COURSE:' + encodeText(itemName(course, lang)),
        'X-COOL-CODE:' + encodeText(course.code),
      )
    if (task) {
      if (item.due) lines.push('DTSTART:' + stamp(item.due))
      lines.push('X-COOL-KIND:TASK', 'X-COOL-DONE:' + (item.done ? 'TRUE' : 'FALSE'))
    } else {
      lines.push('X-COOL-KIND:EVENT')
      if (item.allDay) {
        const lastDay = dayOf(item.end)
        const end =
          item.end.endsWith('T00:00') && lastDay > dayOf(item.start) ? lastDay : moveDay(lastDay, 1)
        lines.push('DTSTART;VALUE=DATE:' + compactDate(item.start), 'DTEND;VALUE=DATE:' + compactDate(end))
      } else {
        lines.push('DTSTART:' + stamp(item.start))
        if (item.end > item.start) lines.push('DTEND:' + stamp(item.end))
      }
      if (item.weeklyUntil)
        lines.push(
          'RRULE:FREQ=WEEKLY;UNTIL=' +
            (item.allDay ? compactDate(item.weeklyUntil) : stamp(item.weeklyUntil + 'T23:59')),
        )
      const room = (lang === 'zh' && item.roomZh) || item.room
      if (room) lines.push('LOCATION:' + encodeText(room))
    }
    const body = (lang === 'zh' && item.bodyZh) || item.body
    if (body) lines.push('DESCRIPTION:' + encodeText(body))
    const link = safeLink(item.url)
    if (link) lines.push('URL:' + link)
    lines.push('END:' + component)
  }
  if (!todosOnly) board.events.forEach(add)
  board.tasks.filter((task) => (todosOnly ? !task.done : task.due)).forEach(add)
  lines.push('END:VCALENDAR')
  return lines.map(foldLine).join('\r\n') + '\r\n'
}
export function downloadCalendar(board: Board, lang: Language, todosOnly = false) {
  downloadFile(
    todosOnly ? 'NTU-One-Todos.ics' : 'NTU-COOL.ics',
    makeCalendar(board, lang, new Date(), todosOnly),
    'text/calendar;charset=utf-8',
  )
}

export function mergeCalendar(before: Board, incoming: CalendarData): Board {
  const courses = new Map(before.courses.map((c) => [c.id, c]))
  const tasks = new Map(before.tasks.map((t) => [t.id, t]))
  const events = new Map(before.events.map((e) => [e.id, e]))
  const aliases = new Map<string, string>()
  // Reuse a manually created course if its official course ID matches the file.
  const byUrl = new Map(
    before.courses.filter((c) => courseRoot(c.url)).map((c) => [courseRoot(c.url), c.id]),
  )
  for (const c of incoming.courses) {
    const existing = byUrl.get(courseRoot(c.url))
    if (existing) aliases.set(c.id, existing)
    else if (!courses.has(c.id))
      courses.set(c.id, { ...c, pinned: courses.size < 3, cover: covers[courses.size % covers.length] })
  }
  const associate = <T extends Task | EventItem>(entry: T) => ({
    ...entry,
    courseId: aliases.get(entry.courseId) ?? entry.courseId,
  })
  for (const ev of incoming.events) {
    events.set(ev.id, associate(ev))
    tasks.delete(ev.id)
  }
  for (const incomingTask of incoming.tasks) {
    const task = associate(incomingTask)
    const old = tasks.get(task.id)
    tasks.set(task.id, old ? { ...refreshTask(task, old), done: old.done, memo: old.memo } : task)
    events.delete(task.id)
  }
  return {
    ...before,
    courses: [...courses.values()],
    tasks: [...tasks.values()],
    events: [...events.values()],
  }
}
