import ICAL from 'ical.js'
import { covers, portal, safeLink } from './model.ts'
import type { Course, EventItem, Task } from './model.ts'
import { dayOf, moveDay, taipeiTime } from './time.ts'

type Component = InstanceType<typeof ICAL.Component>
type Time = InstanceType<typeof ICAL.Time>
export interface CalendarData {
  courses: Course[]
  tasks: Task[]
  events: EventItem[]
  skipped: number
  truncated: boolean
}
const maxItems = 2000
const text = (comp: Component, prop: string) => String(comp.getFirstPropertyValue(prop) ?? '').trim()
function localTime(v: Time, comp: Component, field: string) {
  if (v.year < 1900 || v.year > 2200) throw new Error('Date out of range')
  if (v.isDate) return dayOf(v.toString()) + 'T00:00'
  if (v.zone.tzid !== 'floating') return taipeiTime(v.toJSDate())
  const tz =
    comp.getFirstProperty(field)?.getParameter('tzid') ||
    comp.getFirstProperty('dtstart')?.getParameter('tzid')
  const raw = v.toString().slice(0, 16)
  if (!tz || tz === 'Asia/Taipei' || tz === 'Taipei Standard Time') return raw
  // Some exports supply an IANA identifier without including VTIMEZONE.
  const fmt = new Intl.DateTimeFormat('sv-SE', {
    timeZone: String(tz),
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  })
  const wanted = Date.parse(raw + ':00Z')
  let guess = wanted
  for (let n = 0; n < 3; n++) {
    const actual = Date.parse(fmt.format(new Date(guess)).replace(' ', 'T') + ':00Z')
    if (wanted === actual) break
    guess += wanted - actual
  }
  return taipeiTime(new Date(guess))
}
function courseLabel(comp: Component, summary: string, link: string) {
  const course = text(comp, 'x-cool-course') || summary.match(/\s*\[([^\[\]]+)\]\s*$/)?.[1]?.trim() || ''
  const id = link.match(/\/courses\/(\d+)(?:\b|\/)/)?.[1] || link.match(/course_(\d+)/)?.[1]
  const number = text(comp, 'x-cool-code') || course.match(/\b[A-Za-z]{2,8}\s?\d{3,5}[a-z]?\b/)?.[0] || ''
  const label = course || number || (id ? 'NTU COOL ' + id : '')
  return { course: label, id, number }
}

export function parseCalendar(content: string, today = dayOf(taipeiTime())): CalendarData {
  if (content.length > 2000000) throw new Error('File too large')
  const root = new ICAL.Component(ICAL.parse(content.replace(/^\uFEFF/, '').trim()))
  if (root.name !== 'vcalendar') throw new Error('Expected a calendar')
  const courses = new Map<string, Course>(),
    tasks = new Map<string, Task>(),
    events = new Map<string, EventItem>()
  let skipped = 0,
    truncated = false
  const components = root.getAllSubcomponents().filter((c) => c.name === 'vevent' || c.name === 'vtodo')
  const knownCourses = new Map<string, string | null>()
  const exceptions = new Map<string, Component[]>()
  for (const comp of components) {
    const { course, id } = courseLabel(comp, text(comp, 'summary'), safeLink(text(comp, 'url')))
    if (course && id) {
      const normalized = course.toLowerCase()
      const other = knownCourses.get(normalized)
      knownCourses.set(normalized, other === undefined || other === id ? id : null)
    }
    if (!comp.hasProperty('recurrence-id')) continue
    const uid = text(comp, 'uid')
    const entries = exceptions.get(uid) || []
    entries.push(comp)
    exceptions.set(uid, entries)
  }
  function add(comp: Component, start: Time | null, end: Time | null, sourceUid: string) {
    if (text(comp, 'status').toUpperCase() === 'CANCELLED') {
      skipped++
      return
    }
    const summary = text(comp, 'summary').slice(0, 500)
    const kind = text(comp, 'x-cool-kind')
    if (!summary || (!start && (comp.name !== 'vtodo' || kind === 'EVENT'))) {
      skipped++
      return
    }
    const dateField = comp.name === 'vtodo' && comp.hasProperty('due') ? 'due' : 'dtstart'
    const when = start ? localTime(start, comp, dateField) : ''
    const finish = end ? localTime(end, comp, 'dtend') : ''
    const link = safeLink(text(comp, 'url'))
    const uid = sourceUid || [summary, when, link].join('-')
    const id = 'ics:' + uid
    const isTask =
      kind === 'TASK' ||
      (kind !== 'EVENT' &&
        (comp.name === 'vtodo' ||
          comp.hasProperty('due') ||
          /assignment|due[_-]?date|quiz/i.test(uid + ' ' + link) ||
          /^(?:(?:HW|Assignment|Homework|Quiz|Problem Set)\b|作業|測驗|小考)/i.test(summary)))
    const { course, number, id: explicitId } = courseLabel(comp, summary, link)
    const courseNum = explicitId || knownCourses.get(course.toLowerCase())
    const courseId = course
      ? 'ics-course-' + (courseNum || 'label-' + encodeURIComponent(course.toLowerCase()))
      : ''
    if (courseId && !courses.has(courseId)) {
      courses.set(courseId, {
        id: courseId,
        source: 'calendar',
        title: course,
        code: number || 'NTU COOL',
        teacher: '',
        cover: covers[courses.size % covers.length],
        pinned: courses.size < 3,
        url: courseNum ? portal + '/courses/' + courseNum : undefined,
      })
    }
    const title = summary.replace(/\s*\[[^\[\]]+\]\s*$/, '').trim() || summary
    const metadata = {
      id,
      courseId,
      source: 'calendar' as const,
      title,
      body: text(comp, 'description').slice(0, 12000),
      url: link,
    }
    if (isTask) {
      const due = start?.isDate ? dayOf(when) + 'T23:59' : when
      tasks.set(id, {
        ...metadata,
        due,
        done: text(comp, 'status') === 'COMPLETED' || text(comp, 'x-cool-done') === 'TRUE',
      })
    } else {
      const until = finish < when ? when : finish
      events.set(id, {
        ...metadata,
        start: when,
        end: until,
        allDay: !!start?.isDate,
        room: text(comp, 'location').slice(0, 500),
      })
    }
  }
  for (const comp of components) {
    if (tasks.size + events.size >= maxItems) {
      truncated = true
      break
    }
    if (comp.hasProperty('recurrence-id')) continue
    try {
      const uid = text(comp, 'uid')
      if (uid.length > 1024) {
        skipped++
        continue
      }
      if (comp.name === 'vtodo') {
        const due = comp.getFirstPropertyValue('due') || comp.getFirstPropertyValue('dtstart')
        if (due instanceof ICAL.Time) add(comp, due, due, uid)
        // A plain VTODO can have no date. Never invent a time for invalid or repeating entries.
        else if (!['due', 'dtstart', 'duration', 'rrule', 'rdate'].some((p) => comp.hasProperty(p)))
          add(comp, null, null, uid)
        else skipped++
        continue
      }
      if (!comp.hasProperty('dtstart')) {
        skipped++
        continue
      }
      const ev = new ICAL.Event(comp, { exceptions: exceptions.get(uid) || [] })
      if (!ev.isRecurring()) {
        add(comp, ev.startDate, ev.endDate, uid)
        continue
      }
      const rule = text(comp, 'rrule')
      if (/FREQ=(SECONDLY|MINUTELY|HOURLY)/i.test(rule)) {
        skipped++
        continue
      }
      const iter = ev.iterator()
      const first = moveDay(today, -365),
        last = moveDay(today, 730)
      let iterated = 0
      for (let date = iter.next(); date; date = iter.next()) {
        if (
          ++iterated > 5000 ||
          tasks.size + events.size >= maxItems ||
          date.toString().slice(0, 10) > last
        ) {
          truncated = true
          break
        }
        if (date.toString().slice(0, 10) < first) {
          truncated = true
          continue
        }
        const occurrence = ev.getOccurrenceDetails(date)
        add(
          occurrence.item.component,
          occurrence.startDate,
          occurrence.endDate,
          uid + '#' + date.toString(),
        )
      }
    } catch {
      skipped++
    }
  }
  return {
    courses: [...courses.values()],
    tasks: [...tasks.values()],
    events: [...events.values()],
    skipped,
    truncated,
  }
}
