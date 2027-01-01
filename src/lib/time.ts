import type { EventItem, Language, Task } from './model.ts'

// The planner's wall-clock values always refer to Taiwan, including when a student travels.
export const TZ = 'Asia/Taipei'
const wallClock = new Intl.DateTimeFormat('sv-SE', {
  timeZone: TZ,
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})
export function taipeiTime(date = new Date()) {
  return wallClock.format(date).replace(' ', 'T')
}
export function dayOf(time: string) {
  return time.slice(0, 10)
}
export function timeOf(time: string) {
  return time.slice(11, 16)
}
export function dayDate(day: string) {
  return new Date(dayOf(day) + 'T00:00:00Z')
}
export function dayKey(date: Date) {
  return date.toISOString().slice(0, 10)
}
export function moveDay(day: string, step: number) {
  const date = dayDate(day)
  date.setUTCDate(date.getUTCDate() + step)
  return dayKey(date)
}
export function moveMonth(day: string, step: number) {
  const date = dayDate(day)
  const wanted = date.getUTCDate()
  const first = new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + step, 1))
  first.setUTCDate(
    Math.min(wanted, new Date(Date.UTC(first.getUTCFullYear(), first.getUTCMonth() + 1, 0)).getUTCDate()),
  )
  return dayKey(first)
}
export function week(day: string) {
  const start = moveDay(day, -((dayDate(day).getUTCDay() + 6) % 7))
  return Array.from({ length: 7 }, (_, i) => moveDay(start, i))
}
export function monthDays(day: string) {
  const first = day.slice(0, 7) + '-01'
  const start = week(first)[0]
  const until = moveMonth(first, 1)
  const days: string[] = []
  for (let d = start; d < until || days.length % 7 !== 0; d = moveDay(d, 1)) days.push(d)
  return days
}
export function formatDay(
  day: string,
  lang: Language,
  style:
    | 'full'
    | 'medium'
    | 'short'
    | 'week'
    | 'weekday'
    | 'month'
    | 'shortMonth'
    | 'monthName'
    | 'long' = 'short',
) {
  const opts: Intl.DateTimeFormatOptions = {
    full: { weekday: 'long', month: 'long', day: 'numeric', year: 'numeric' },
    medium: { weekday: 'short', month: 'short', day: 'numeric' },
    short: { month: 'short', day: 'numeric' },
    week: { weekday: 'short' },
    weekday: { weekday: 'long' },
    month: { year: 'numeric', month: 'long' },
    shortMonth: { year: 'numeric', month: 'short' },
    monthName: { month: 'long' },
    long: { month: 'long', day: 'numeric' },
  }[style] as Intl.DateTimeFormatOptions
  return new Intl.DateTimeFormat(lang === 'zh' ? 'zh-TW' : 'en-US', { timeZone: 'UTC', ...opts }).format(
    dayDate(day),
  )
}
export function relativeDay(day: string, today: string, lang: Language) {
  if (dayOf(day) === today) return lang === 'zh' ? '今天' : 'Today'
  if (dayOf(day) === moveDay(today, 1)) return lang === 'zh' ? '明天' : 'Tomorrow'
  if (dayOf(day) === moveDay(today, -1)) return lang === 'zh' ? '昨天' : 'Yesterday'
  return formatDay(day, lang)
}
export function timeAgo(posted: string, now: string, lang: Language) {
  const elapsed = Math.floor((Date.parse(now + ':00+08:00') - Date.parse(posted + ':00+08:00')) / 60000)
  if (elapsed < 1) return lang === 'zh' ? '剛剛' : 'Just now'
  if (elapsed < 60) return lang === 'zh' ? elapsed + ' 分鐘前' : elapsed + ' min ago'
  if (elapsed < 24 * 60 && dayOf(posted) === dayOf(now)) {
    const h = Math.floor(elapsed / 60)
    return lang === 'zh' ? h + ' 小時前' : h + (h === 1 ? ' hr ago' : ' hrs ago')
  }
  return relativeDay(posted, dayOf(now), lang)
}
export function byDeadline(latestFirst: boolean) {
  return (a: Task, b: Task) =>
    Number(!a.due) - Number(!b.due) ||
    (latestFirst ? b.due.localeCompare(a.due) : a.due.localeCompare(b.due)) ||
    a.title.localeCompare(b.title)
}
const earliest = byDeadline(false)
export function taskSort(a: Task, b: Task) {
  return Number(a.done) - Number(b.done) || earliest(a, b)
}
export function eventsOn(events: EventItem[], day: string) {
  const list: EventItem[] = []
  for (const ev of events) {
    if (dayOf(ev.start) > day) continue
    if (ev.weeklyUntil) {
      if (day <= ev.weeklyUntil && dayDate(ev.start).getUTCDay() === dayDate(day).getUTCDay()) {
        list.push({ ...ev, start: day + ev.start.slice(10), end: day + ev.end.slice(10), occurrence: day })
      }
    } else if (dayOf(ev.start) === day || ev.end > day + 'T00:00') list.push(ev)
  }
  return list.sort((a, b) => a.start.localeCompare(b.start))
}
export function nextEvent(ev: EventItem, today: string) {
  if (!ev.weeklyUntil || dayOf(ev.start) >= today) return ev
  const offset = (dayDate(ev.start).getUTCDay() - dayDate(today).getUTCDay() + 7) % 7
  const day = moveDay(today, offset)
  return day <= ev.weeklyUntil
    ? { ...ev, start: day + ev.start.slice(10), end: day + ev.end.slice(10) }
    : ev
}
export function eventTime(ev: EventItem, lang: Language) {
  if (ev.allDay) return lang === 'zh' ? '全天' : 'All day'
  if (ev.start === ev.end) return timeOf(ev.start)
  const end = dayOf(ev.start) === dayOf(ev.end) ? '' : formatDay(ev.end, lang) + ' '
  return timeOf(ev.start) + ' – ' + end + timeOf(ev.end)
}
