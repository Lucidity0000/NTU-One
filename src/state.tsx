import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { emptyBoard, itemName, mergeLive } from './lib/model'
import type {
  Board,
  Course,
  Detail,
  Language,
  ModalState,
  Named,
  Page,
  Profile,
  Task,
  Workspace,
} from './lib/model'
import { dayOf, taipeiTime } from './lib/time'
import { sampleBoard } from './lib/sample'
import { android } from './lib/android'

const pages: Page[] = [
  'dashboard',
  'courses',
  'course',
  'assignments',
  'calendar',
  'announcements',
  'grades',
]
const titles: Record<Page, [string, string]> = {
  dashboard: ['Dashboard', '首頁'],
  courses: ['My courses', '我的課程'],
  course: ['My courses', '我的課程'],
  assignments: ['Assignments', '作業'],
  calendar: ['Calendar', '行事曆'],
  announcements: ['Announcements', '公告'],
  grades: ['Grades', '成績'],
}
type Msg = { text: string; undo?: () => void }
interface Route {
  page: Page
  param: string
}
function parseRoute(): Route {
  const [, part, param] = location.hash.split('/')
  return { page: pages.includes(part as Page) ? (part as Page) : 'dashboard', param: param || '' }
}
const key = 'cool-v1:'
function read<T>(store: 'localStorage' | 'sessionStorage', name: string, init: () => T): T {
  try {
    const text = window[store].getItem(key + name)
    if (text) return JSON.parse(text)
  } catch {
    return init()
  }
  return init()
}
function clearAccounts(except?: string) {
  try {
    for (const name of Object.keys(sessionStorage)) {
      if (name.startsWith(key + 'user-') && name !== key + except) sessionStorage.removeItem(name)
    }
  } catch {
    /* Session storage can be unavailable in private browsing. */
  }
}
function initProfile(): Profile {
  const p = read<Profile>('localStorage', 'profile', () => ({
    language: android && navigator.language.toLowerCase().startsWith('zh') ? 'zh' : 'en',
    name: '',
    workspace: 'demo',
  }))
  if (p.workspace === 'connected') p.workspace = 'personal'
  return p
}
function loadData(mode: Workspace) {
  if (mode === 'connected') return emptyBoard()
  return read<Board>('localStorage', mode, mode === 'demo' ? sampleBoard : emptyBoard)
}
interface InstallPrompt extends Event {
  prompt: () => Promise<{ outcome: 'accepted' | 'dismissed' }>
}
export function useStudentApp() {
  const [profile, setProfile] = useState(initProfile)
  const [board, setBoard] = useState<Board>(() => loadData(profile.workspace))
  const [route, setRoute] = useState(parseRoute)
  const [dialogs, setDialogs] = useState<ModalState[]>([])
  const [now, setNow] = useState(taipeiTime)
  const [message, showMessage] = useState<Msg>()
  const [storageError, setStorageError] = useState(false)
  const [connectedName, setConnectedName] = useState('')
  const [ready, setReady] = useState(false)
  const [lastSync, setLastSync] = useState('')
  const [syncing, setSyncing] = useState(false)
  const [syncIssue, setSyncIssue] = useState<'partial' | 'failed' | ''>('')
  const [installed, setInstalled] = useState(
    () => android || window.matchMedia('(display-mode: standalone)').matches,
  )
  const [installEvent, setInstallEvent] = useState<InstallPrompt>()
  const [online, setOnline] = useState(navigator.onLine)
  const syncGeneration = useRef(0)
  const liveId = useRef('')
  const { language: lang, workspace } = profile
  const today = dayOf(now)
  const t = useCallback((en: string, zh: string) => (lang === 'zh' ? zh : en), [lang])
  const title = useCallback((item: Named) => itemName(item, lang), [lang])
  const body = useCallback(
    (item: Detail) => (lang === 'zh' && item.bodyZh ? item.bodyZh : item.body),
    [lang],
  )
  const teacher = useCallback(
    (course: Course) => (lang === 'zh' && course.teacherZh ? course.teacherZh : course.teacher),
    [lang],
  )
  const name =
    workspace === 'demo'
      ? t('Alex Chen', '陳柏宇')
      : workspace === 'connected'
        ? connectedName
        : profile.name || t('Student', '同學')
  const courseById = useCallback((id: string) => board.courses.find((c) => c.id === id), [board.courses])
  const pageTitle = useCallback((page: Page) => t(...titles[page]), [t])
  const unread = useMemo(() => board.announcements.filter((a) => !a.read), [board.announcements])
  const notify = useCallback((text: string, undo?: () => void) => showMessage({ text, undo }), [])
  const open = useCallback((dialog: ModalState) => setDialogs((current) => [...current, dialog]), [])
  const close = useCallback(() => setDialogs((current) => current.slice(0, -1)), [])
  const dismiss = useCallback(() => setDialogs([]), [])
  const active = dialogs.at(-1)
  const navigate = useCallback(
    (page: Page, param?: string) => {
      dismiss()
      const url = '#/' + page + (param ? '/' + param : '')
      if (page === 'calendar' && param && parseRoute().page === 'calendar') {
        history.replaceState(null, '', url)
        setRoute(parseRoute())
      } else if (url === location.hash) window.scrollTo(0, 0)
      else location.hash = url
    },
    [dismiss],
  )
  // Bookmarks and university sign-in callbacks may still use the old Settings URL.
  const openProfile = useCallback(() => {
    history.replaceState(null, '', '#/dashboard')
    setRoute(parseRoute())
    setDialogs([{ kind: 'profile' }])
  }, [])
  useEffect(() => {
    const change = () => {
      if (location.hash === '#/settings') openProfile()
      else {
        setRoute(parseRoute())
        dismiss()
      }
      window.scrollTo(0, 0)
    }
    if (location.hash === '#/settings') openProfile()
    const update = () => {
      setNow(taipeiTime())
      setOnline(navigator.onLine)
    }
    const shortcut = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault()
        if (document.querySelector('dialog form')) return
        setDialogs((current) =>
          current.at(-1)?.kind === 'search' ? current.slice(0, -1) : [...current, { kind: 'search' }],
        )
      }
    }
    const keepPrompt = (e: Event) => {
      e.preventDefault()
      setInstallEvent(e as InstallPrompt)
    }
    const onInstall = () => {
      setInstalled(true)
      setInstallEvent(undefined)
    }
    const timer = window.setInterval(update, 30000)
    window.addEventListener('hashchange', change)
    window.addEventListener('focus', update)
    window.addEventListener('online', update)
    window.addEventListener('offline', update)
    window.addEventListener('keydown', shortcut)
    window.addEventListener('beforeinstallprompt', keepPrompt)
    window.addEventListener('appinstalled', onInstall)
    return () => {
      clearInterval(timer)
      window.removeEventListener('hashchange', change)
      window.removeEventListener('focus', update)
      window.removeEventListener('online', update)
      window.removeEventListener('offline', update)
      window.removeEventListener('keydown', shortcut)
      window.removeEventListener('beforeinstallprompt', keepPrompt)
      window.removeEventListener('appinstalled', onInstall)
    }
  }, [dismiss, openProfile])
  useEffect(() => {
    document.documentElement.lang = lang === 'zh' ? 'zh-Hant' : 'en'
    document.title = pageTitle(route.page) + ' · NTU COOL'
  }, [lang, route.page, pageTitle])
  useEffect(() => {
    if (workspace === 'connected') return
    const receive = (event: StorageEvent) => {
      if (event.key !== key + workspace || !event.newValue) return
      // Several edits can arrive together from another tab. Read the latest copy.
      setBoard(loadData(workspace))
    }
    window.addEventListener('storage', receive)
    return () => window.removeEventListener('storage', receive)
  }, [workspace])
  useEffect(() => {
    if (!message) return
    const timeout = setTimeout(() => showMessage(undefined), message.undo ? 5500 : 3500)
    return () => clearTimeout(timeout)
  }, [message])
  useEffect(() => {
    try {
      localStorage.setItem(key + 'profile', JSON.stringify(profile))
      if (workspace !== 'connected') localStorage.setItem(key + workspace, JSON.stringify(board))
      else if (liveId.current) sessionStorage.setItem(key + liveId.current, JSON.stringify(board))
      setStorageError(false)
    } catch {
      setStorageError(true)
    }
  }, [profile, board, workspace])
  const setLanguage = (language: Language) => setProfile((p) => ({ ...p, language }))
  const update = (fn: (data: Board) => Board) => setBoard(fn)
  const toggleTask = (task: Task) => {
    if (task.submitted) return
    const set = (done: boolean) =>
      setBoard((b) => ({ ...b, tasks: b.tasks.map((it) => (it.id === task.id ? { ...it, done } : it)) }))
    set(!task.done)
    notify(
      task.done ? t('Task reopened', '已重新開啟待辦事項') : t('Task completed', '已完成待辦事項'),
      () => set(task.done),
    )
  }
  const markRead = (id: string, read: boolean) =>
    setBoard((b) => ({
      ...b,
      announcements: b.announcements.map((a) => (a.id === id ? { ...a, read } : a)),
    }))
  const readNews = (id: string) => {
    markRead(id, true)
    open({ kind: 'news', id })
  }
  const saveNews = (id: string) =>
    setBoard((b) => ({
      ...b,
      announcements: b.announcements.map((a) => (a.id === id ? { ...a, saved: !a.saved } : a)),
    }))
  const pin = (course: Course) => {
    setBoard((b) => ({
      ...b,
      courses: b.courses.map((c) => (c.id === course.id ? { ...c, pinned: !c.pinned } : c)),
    }))
    notify(
      course.pinned ? t('Removed from favorites', '已從最愛移除') : t('Added to favorites', '已加入最愛'),
    )
  }
  const changeWorkspace = (mode: 'demo' | 'personal', nextBoard?: Board) => {
    syncGeneration.current++
    setSyncing(false)
    setBoard(nextBoard ?? loadData(mode))
    setProfile((p) => ({ ...p, workspace: mode }))
    showMessage(undefined)
    navigate('dashboard')
  }
  // Keep the old planner intact if an import exceeds the browser's storage quota.
  const importPersonal = (next: Board) => {
    if (workspace === 'connected') return false
    try {
      localStorage.setItem(key + 'personal', JSON.stringify(next))
    } catch {
      return false
    }
    changeWorkspace('personal', next)
    return true
  }
  const sync = useCallback(
    async (initial = false) => {
      const generation = ++syncGeneration.current
      setSyncing(true)
      try {
        const response = await fetch('/api/sync', {
          headers: { Accept: 'application/json' },
          cache: 'no-store',
          signal: AbortSignal.timeout(45000),
        })
        if (response.status === 401 && generation === syncGeneration.current) {
          clearAccounts()
          liveId.current = ''
          setConnectedName('')
          setLastSync('')
          setSyncIssue('')
          setBoard(loadData('personal'))
          setProfile((p) => ({ ...p, workspace: 'personal' }))
          openProfile()
          notify(t('Your session expired. Sign in to NTU COOL again.', '連線已逾時，請重新登入 NTU COOL。'))
          return
        }
        if (!response.ok) throw new Error()
        const {
          data,
          user,
          partial,
        }: { data: Board; user: { id: string; name: string }; partial: boolean } = await response.json()
        if (generation !== syncGeneration.current) return
        const id = 'user-' + user.id
        const starting = initial || liveId.current !== id
        clearAccounts(id)
        liveId.current = id
        setBoard((prev) =>
          mergeLive(starting ? read('sessionStorage', id, emptyBoard) : prev, data, partial),
        )
        setSyncIssue(partial ? 'partial' : '')
        setConnectedName(user.name)
        setLastSync(taipeiTime())
        setProfile((p) => ({ ...p, workspace: 'connected' }))
        if (partial)
          notify(
            t('Some course data was unavailable. Check NTU COOL.', '部分資料無法取得，請查看 NTU COOL。'),
          )
        else if (!initial) notify(t('NTU COOL is up to date', 'NTU COOL 已更新'))
      } catch {
        if (generation === syncGeneration.current) setSyncIssue('failed')
      } finally {
        if (generation === syncGeneration.current) setSyncing(false)
      }
    },
    [notify, t, openProfile],
  )
  const startup = useRef({ sync, t })
  useEffect(() => {
    if (android || window.__coolAssets) return
    const controller = new AbortController()
    const auth = new URLSearchParams(location.search).get('auth')
    const { sync, t } = startup.current
    if (auth) {
      history.replaceState(null, '', location.pathname + location.hash)
      if (auth !== 'success')
        notify(t('Sign-in was cancelled or could not be completed.', '登入已取消或未能完成。'))
    }
    fetch('/api/status', { signal: controller.signal, cache: 'no-store' })
      .then((res) => res.json())
      .then((status) => {
        if (controller.signal.aborted) return
        setReady(!!status.configured)
        if (status.signedIn) sync(true)
        else clearAccounts()
      })
      .catch(() => {})
    return () => controller.abort()
  }, [notify])
  const signOut = async () => {
    const ok = await fetch('/api/signout', { method: 'POST', headers: { 'X-COOL': 'signout' } })
      .then((r) => r.ok)
      .catch(() => false)
    if (!ok) {
      notify(t('Connect to the internet to finish signing out.', '請連上網路以完成登出。'))
      return
    }
    clearAccounts()
    setSyncIssue('')
    liveId.current = ''
    setConnectedName('')
    setLastSync('')
    changeWorkspace('personal')
    notify(t('Signed out of the companion app', '已登出此應用程式'))
  }
  return {
    board,
    profile,
    workspace,
    lang,
    name,
    route,
    pageTitle,
    t,
    title,
    teacher,
    body,
    courseById,
    setLanguage,
    setProfile,
    now,
    today,
    update,
    navigate,
    active,
    open,
    close,
    dismiss,
    toggleTask,
    markRead,
    readNews,
    saveNews,
    pin,
    unread,
    notify,
    message,
    showMessage,
    changeWorkspace,
    storageError,
    online,
    ready,
    sync,
    syncing,
    syncIssue,
    lastSync,
    signOut,
    installed,
    installEvent,
    setInstallEvent,
    importPersonal,
    loadPersonal: () => (workspace === 'personal' ? board : loadData('personal')),
  }
}
export type AppState = ReturnType<typeof useStudentApp>
const State = createContext<AppState | null>(null)
export function StudentProvider({ children }: { children: ReactNode }) {
  const state = useStudentApp()
  return <State.Provider value={state}>{children}</State.Provider>
}
export function useApp() {
  const state = useContext(State)
  if (!state) throw new Error('Missing student context')
  return state
}
