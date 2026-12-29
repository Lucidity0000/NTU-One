export type Language = 'en' | 'zh'
export type Workspace = 'demo' | 'personal' | 'connected'
export type Page =
  'dashboard' | 'courses' | 'assignments' | 'calendar' | 'announcements' | 'grades' | 'settings' | 'course'
export const covers = ['code', 'math', 'economics', 'design', 'biology', 'literature'] as const
export type Cover = (typeof covers)[number]
export type Source = 'local' | 'calendar' | 'cool'

export interface Named {
  title: string
  titleZh?: string
}
export interface Item extends Named {
  id: string
  url?: string
  source?: Source
}
export interface Course extends Item {
  code: string
  teacher: string
  teacherZh?: string
  cover: Cover
  pinned: boolean
  notes?: string
  notesZh?: string
}
export interface Detail extends Item {
  courseId: string
  body: string
  bodyZh?: string
}
export interface Task extends Detail {
  due: string
  done: boolean
  submitted?: boolean
  points?: number
  memo?: string
}
export interface EventItem extends Detail {
  start: string
  end: string
  room: string
  roomZh?: string
  allDay?: boolean
  weeklyUntil?: string
  occurrence?: string
}
export interface Announcement extends Detail {
  posted: string
  read: boolean
  saved: boolean
}
export interface Grade extends Item {
  courseId: string
  score: number
  total: number
  date: string
}
export interface Board {
  courses: Course[]
  tasks: Task[]
  events: EventItem[]
  announcements: Announcement[]
  grades: Grade[]
}
export interface Profile {
  name: string
  language: Language
  workspace: Workspace
}
export type ModalState =
  | { kind: 'task' | 'event' | 'news'; id: string; date?: string }
  | {
      kind: 'edit-task' | 'edit-event' | 'edit-course' | 'edit-grade'
      id?: string
      courseId?: string
      date?: string
    }
  | { kind: 'search' | 'notifications' | 'profile' | 'menu' | 'help' | 'import' | 'install' | 'restore' }
export const portal = 'https://cool.ntu.edu.tw'
export const support = 'https://www.dlc.ntu.edu.tw/'
export function emptyBoard(): Board {
  return { courses: [], tasks: [], events: [], announcements: [], grades: [] }
}
export function newId() {
  return (
    globalThis.crypto?.randomUUID?.() ??
    'local-' + Date.now().toString(36) + Math.random().toString(36).slice(2)
  )
}
export function itemName(item: Named, lang: Language) {
  return lang === 'zh' && item.titleZh ? item.titleZh : item.title
}
export function upsert<T extends { id: string }>(items: T[], item: T): T[] {
  return items.some((i) => i.id === item.id)
    ? items.map((i) => (i.id === item.id ? item : i))
    : [...items, item]
}
export function safeLink(value: string | undefined) {
  if (!value) return ''
  try {
    const u = new URL(value)
    if (u.protocol !== 'https:' || u.hostname !== 'cool.ntu.edu.tw' || u.port || u.username || u.password)
      return ''
    return u.href
  } catch {
    return ''
  }
}
export function deleteCourse(board: Board, id: string): Board {
  const keepOthers = (entry: { courseId: string }) => entry.courseId !== id
  return {
    courses: board.courses.filter((c) => c.id !== id),
    tasks: board.tasks.filter(keepOthers),
    events: board.events.filter(keepOthers),
    announcements: board.announcements.filter(keepOthers),
    grades: board.grades.filter(keepOthers),
  }
}
export function mergeLive(local: Board, live: Board, partial = false): Board {
  const withLocal = <T extends Item>(before: T[], after: T[]) => {
    const ids = new Set(after.map((item) => item.id))
    return [...after, ...before.filter((i) => i.source !== 'cool' || (partial && !ids.has(i.id)))]
  }
  const existingTasks = new Map(local.tasks.map((t) => [t.id, t]))
  const existingPosts = new Map(local.announcements.map((a) => [a.id, a]))
  return {
    courses: withLocal(
      local.courses,
      live.courses.map((c) => {
        const old = local.courses.find((x) => x.id === c.id)
        return old ? { ...c, pinned: old.pinned, cover: old.cover, notes: old.notes } : c
      }),
    ),
    events: withLocal(local.events, live.events),
    tasks: withLocal(
      local.tasks,
      live.tasks.map((t) => {
        const old = existingTasks.get(t.id)
        return {
          ...t,
          done: t.submitted || (old?.submitted ? false : old?.done) || t.done,
          memo: old?.memo,
        }
      }),
    ),
    announcements: withLocal(
      local.announcements,
      live.announcements.map((a) => {
        const old = existingPosts.get(a.id)
        return { ...a, read: old?.read ?? a.read, saved: old?.saved ?? a.saved }
      }),
    ),
    grades: withLocal(local.grades, live.grades),
  }
}

export function courseRoot(url?: string) {
  const href = safeLink(url)
  if (!href) return ''
  const id = new URL(href).pathname.match(/^\/courses\/(\d+)(?:\/|$)/)?.[1]
  return id ? portal + '/courses/' + id : ''
}
