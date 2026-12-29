import { asset } from './lib/assets'
import {
  ArrowUpRight,
  BadgeHelp,
  Bell,
  BookOpen,
  CalendarDays,
  ChartNoAxesColumn,
  ChevronDown,
  CircleCheck,
  ClipboardList,
  CloudOff,
  LayoutDashboard,
  Megaphone,
  Menu,
  Search,
  Settings,
  X,
} from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import type { Page } from './lib/model'
import { portal } from './lib/model'
import { useApp } from './state'
import { Home } from './components/Home'
import { IconButton } from './components/Common'
import { Pages } from './components/Pages'
import { Dialogs } from './components/Dialogs'

const navItems: [Page, LucideIcon][] = [
  ['dashboard', LayoutDashboard],
  ['courses', BookOpen],
  ['assignments', ClipboardList],
  ['calendar', CalendarDays],
  ['announcements', Megaphone],
  ['grades', ChartNoAxesColumn],
]
export function Logo() {
  const { navigate } = useApp()
  return (
    <button className="brand" onClick={() => navigate('dashboard')} aria-label="NTU COOL">
      <img src={asset('/icon.svg')} alt="" />
      <span>
        NTU <em>COOL</em>
      </span>
    </button>
  )
}
export function Avatar() {
  const { workspace, name } = useApp()
  return workspace === 'demo' ? (
    <img className="avatar" src={asset('/alex.svg')} alt="" />
  ) : (
    <span className="avatar initials">
      {name
        .split(/\s+/)
        .slice(0, 2)
        .map((s) => s[0])
        .join('')
        .toUpperCase()}
    </span>
  )
}
export function Sidebar({ mobile = false }: { mobile?: boolean }) {
  const { route, navigate, pageTitle, t, board, title, open, dismiss } = useApp()
  const favorites = board.courses.filter((c) => c.pinned)
  const todo = board.tasks.filter((task) => !task.done).length
  const active = route.page === 'course' ? 'courses' : route.page
  return (
    <div className="side-content">
      <div className="brand-row">
        <Logo />
        {mobile && <IconButton icon={X} label={t('Close menu', '關閉選單')} onClick={dismiss} />}
      </div>
      <nav className="side-nav" aria-label={t('Main navigation', '主要導覽')}>
        {navItems.map(([page, Icon]) => (
          <button
            key={page}
            className="nav-item"
            aria-current={active === page ? 'page' : undefined}
            onClick={() => navigate(page)}
          >
            <Icon size={20} />
            {pageTitle(page)}
            {page === 'assignments' && todo > 0 && (
              <span className="count" title={String(todo)}>
                <span aria-hidden="true">{todo > 99 ? '99+' : todo}</span>
                <span className="sr-only">{todo}</span>
              </span>
            )}
          </button>
        ))}
      </nav>
      {favorites.length > 0 && (
        <div className="favorites">
          <div className="eyebrow">{t('Favorites', '我的最愛')}</div>
          {favorites.map((c) => (
            <button
              key={c.id}
              className={'nav-item ' + c.cover}
              onClick={() => navigate('course', c.id)}
              aria-current={route.page === 'course' && route.param === c.id ? 'page' : undefined}
            >
              <i className="color-dot" />
              <span className="ellip">{title(c)}</span>
            </button>
          ))}
        </div>
      )}
      <div className="side-bottom">
        <a className="nav-item" href={portal} target="_blank" rel="noopener noreferrer">
          <ArrowUpRight size={20} />
          {t('NTU COOL portal', 'NTU COOL 平臺')}
        </a>
        <button
          className="nav-item"
          aria-current={active === 'settings' ? 'page' : undefined}
          onClick={() => navigate('settings')}
        >
          <Settings size={20} />
          {pageTitle('settings')}
        </button>
        <button className="nav-item" onClick={() => open({ kind: 'help' })}>
          <BadgeHelp size={20} />
          {t('Help & support', '說明與支援')}
        </button>
      </div>
    </div>
  )
}
function Header() {
  const { pageTitle, route, t, open, unread, name, workspace } = useApp()
  return (
    <header className="topbar">
      <div className="topbar-inner">
        <IconButton
          size={24}
          className="menu-btn"
          icon={Menu}
          label={t('Open menu', '開啟選單')}
          onClick={() => open({ kind: 'menu' })}
        />
        <div className="page-title">{pageTitle(route.page)}</div>
        <div className="mobile-brand">
          <Logo />
          {workspace === 'demo' && (
            <button className="demo-badge" onClick={() => open({ kind: 'profile' })}>
              {t('Demo', '示範')}
            </button>
          )}
        </div>
        <div className="header-actions">
          <button
            aria-keyshortcuts="Control+k Meta+k"
            className="search-btn"
            onClick={() => open({ kind: 'search' })}
          >
            <Search size={19} />
            <span>{t('Search anything...', '搜尋課程、作業…')}</span>
            <kbd>{navigator.platform.toLowerCase().includes('mac') ? '⌘ K' : 'Ctrl K'}</kbd>
          </button>
          <button
            className="icon-btn bell"
            aria-label={t('Notifications', '通知') + (unread.length ? ' (' + unread.length + ')' : '')}
            onClick={() => open({ kind: 'notifications' })}
          >
            <Bell size={21} />
            {unread.length > 0 && <i />}
          </button>
          <button className="profile" aria-haspopup="dialog" onClick={() => open({ kind: 'profile' })}>
            <span className="sr-only">{t('Account menu', '帳號選單')}</span>
            <Avatar />
            <span className="profile-copy">
              <b className="ellip">{name}</b>
              <span>
                {workspace === 'demo'
                  ? t('Demo student', '示範學生')
                  : workspace === 'connected'
                    ? t('Connected', '已連線')
                    : t('Personal planner', '個人計畫')}
              </span>
            </span>
            <ChevronDown size={16} />
          </button>
        </div>
      </div>
    </header>
  )
}
function MobileNav() {
  const { t, route, navigate, open } = useApp()
  const names = [t('Home', '首頁'), t('Courses', '課程'), t('Tasks', '作業'), t('Calendar', '行事曆')]
  return (
    <nav className="mobile-nav" aria-label={t('Main navigation', '主要導覽')}>
      {navItems.slice(0, 4).map(([page, Icon], i) => (
        <button
          key={page}
          aria-current={
            route.page === page || (route.page === 'course' && page === 'courses') ? 'page' : undefined
          }
          onClick={() => navigate(page)}
        >
          <Icon size={21} />
          {names[i]}
        </button>
      ))}
      <button onClick={() => open({ kind: 'menu' })}>
        <Menu size={21} />
        {t('More', '更多')}
      </button>
    </nav>
  )
}
export function Toast() {
  const { message, t, showMessage } = useApp()
  return message ? (
    <div role="status" className="toast">
      <CircleCheck size={18} />
      <span>{message.text}</span>
      {message.undo && (
        <button
          onClick={() => {
            message.undo?.()
            showMessage(undefined)
          }}
        >
          {t('Undo', '復原')}
        </button>
      )}
      <IconButton icon={X} size={16} label={t('Dismiss', '關閉')} onClick={() => showMessage(undefined)} />
    </div>
  ) : null
}
export default function App() {
  const { route, t, active, online, storageError, syncIssue, sync, syncing, signOut, workspace } = useApp()
  return (
    <>
      <a
        className="skip-link"
        href="#main"
        onClick={(e) => {
          e.preventDefault()
          document.getElementById('main')?.focus()
        }}
      >
        {t('Skip to content', '跳至內容')}
      </a>
      <aside className="sidebar">
        <Sidebar />
      </aside>
      <div className="workspace">
        <Header />
        <main id="main" tabIndex={-1}>
          {!online && (
            <div className="notice">
              <CloudOff size={16} />
              {t('Offline · Showing saved data', '離線中 · 顯示已儲存的資料')}
            </div>
          )}
          {syncIssue && (
            <div className="notice warning sync-issue" role="status">
              <span>
                {syncIssue === 'partial'
                  ? t(
                      'Some course data may be missing or out of date.',
                      '部分課程資料可能不完整或尚未更新。',
                    )
                  : t('Unable to refresh NTU COOL data.', '無法更新 NTU COOL 資料。')}
              </span>
              <button
                className="link"
                disabled={syncing || !online}
                onClick={() => sync(workspace !== 'connected')}
              >
                {syncing ? t('Syncing…', '同步中…') : t('Try again', '重試')}
              </button>
              {workspace !== 'connected' && (
                <button className="link" onClick={signOut}>
                  {t('Sign out', '登出')}
                </button>
              )}
            </div>
          )}
          {storageError && (
            <div role="alert" className="notice warning">
              {t(
                'Storage unavailable. Changes may be lost when you leave.',
                '無法儲存資料，離開後可能遺失變更。',
              )}
            </div>
          )}
          {route.page === 'dashboard' ? (
            <Home />
          ) : (
            <Pages key={route.page === 'calendar' ? 'calendar' : route.page + route.param} />
          )}
        </main>
      </div>
      <MobileNav />
      {active ? <Dialogs /> : <Toast />}
    </>
  )
}
