import { useLayoutEffect, useRef, useState } from 'react'
import {
  ArrowRight,
  ArrowUpRight,
  Bell,
  BookOpen,
  CalendarDays,
  CheckCheck,
  ClipboardList,
  CornerDownLeft,
  Megaphone,
  Search,
  X,
} from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import { useApp } from '../state'
import { formatDay, nextEvent, taskSort } from '../lib/time'
import { DialogHeader, Empty, IconButton, NewsRow } from './Common'

interface Result {
  key: string
  name: string
  subtitle: string
  icon: LucideIcon
  run: () => void
  keywords?: string
}

export function SearchDialog() {
  const { t, board, title, teacher, courseById, body, lang, today, open, close, navigate, readNews } =
    useApp()
  const [text, setText] = useState('')
  const [index, select] = useState(0)
  const list = useRef<HTMLDivElement>(null)
  const input = useRef<HTMLInputElement>(null)
  const query = text.toLocaleLowerCase().trim()
  const label = (id: string) => {
    const c = courseById(id)
    return c ? title(c) : t('Personal', '個人')
  }
  const courses: Result[] = board.courses.map((c) => ({
    key: c.id,
    name: title(c),
    subtitle: c.code + ' · ' + t('Course', '課程'),
    keywords: [teacher(c), c.title, c.titleZh].join(' '),
    icon: BookOpen,
    run: () => navigate('course', c.id),
  }))
  const tasks: Result[] = board.tasks
    .slice()
    .sort(taskSort)
    .map((task) => ({
      key: task.id,
      name: title(task),
      subtitle: label(task.courseId) + ' · ' + t('Task', '待辦事項'),
      icon: ClipboardList,
      keywords: [body(task), task.title, task.titleZh, task.memo].join(' '),
      run: () => open({ kind: 'task', id: task.id }),
    }))
  const news: Result[] = board.announcements.map((post) => ({
    key: post.id,
    name: title(post),
    subtitle: label(post.courseId) + ' · ' + t('Announcement', '公告'),
    icon: Megaphone,
    keywords: [body(post), post.title, post.titleZh].join(' '),
    run: () => readNews(post.id),
  }))
  const events: Result[] = board.events
    .map((e) => nextEvent(e, today))
    .map((ev) => ({
      key: ev.id,
      name: title(ev),
      subtitle: formatDay(ev.start, lang, 'medium') + ' · ' + t('Event', '行程'),
      keywords: [label(ev.courseId), body(ev), ev.room, ev.roomZh].join(' '),
      icon: CalendarDays,
      run: () => open({ kind: 'event', id: ev.id, date: ev.start.slice(0, 10) }),
    }))
  function relevance(result: Result) {
    const name = result.name.toLocaleLowerCase()
    if (name === query) return 0
    if (name.startsWith(query)) return 1
    if (name.includes(query)) return 2
    if (result.subtitle.toLocaleLowerCase().includes(query)) return 3
    return result.keywords?.toLocaleLowerCase().includes(query) ? 4 : 5
  }
  const results = query
    ? [...courses, ...tasks, ...news, ...events]
        .map((item) => ({ item, rank: relevance(item) }))
        .filter((hit) => hit.rank < 5)
        .sort((a, b) => a.rank - b.rank)
        .slice(0, 60)
        .map((hit) => hit.item)
    : [...courses.slice(0, 3), ...tasks.slice(0, 3)]
  useLayoutEffect(() => {
    input.current?.focus()
  }, [])
  useLayoutEffect(() => {
    list.current?.children[index]?.scrollIntoView({ block: 'nearest' })
  }, [index])
  return (
    <>
      <div className="dialog-header search-header">
        <Search size={21} />
        <input
          ref={input}
          autoFocus
          role="combobox"
          aria-label={t('Search everything', '搜尋所有項目')}
          aria-expanded={true}
          aria-controls="search-results"
          aria-activedescendant={results.length ? 'item-' + index : undefined}
          placeholder={t('Search courses, tasks…', '搜尋課程、待辦事項、公告…')}
          value={text}
          onChange={(e) => {
            setText(e.target.value)
            select(0)
          }}
          onKeyDown={(e) => {
            if (e.nativeEvent.isComposing || !results.length) return
            if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
              e.preventDefault()
              select((index + (e.key === 'ArrowDown' ? 1 : -1) + results.length) % results.length)
            }
            if (e.key === 'Enter') {
              e.preventDefault()
              results[index]?.run()
            }
          }}
        />
        <IconButton icon={X} label={t('Close', '關閉')} onClick={close} />
      </div>
      <div className="dialog-body search-results">
        <h2 className="eyebrow" id="dialog-heading">
          {query ? t('Search results', '搜尋結果') : t('Quick access', '快速存取')}
        </h2>
        <div role="listbox" id="search-results" aria-labelledby="dialog-heading" ref={list}>
          {results.map(({ key, name, subtitle, icon: Icon, run }, i) => (
            <button
              tabIndex={-1}
              key={key}
              role="option"
              id={'item-' + i}
              aria-selected={i === index}
              onClick={run}
            >
              <Icon size={18} />
              <span>
                <strong className="ellip">{name}</strong>
                <span className="muted ellip">{subtitle}</span>
              </span>
              {i === index ? <CornerDownLeft size={16} /> : <ArrowUpRight size={16} />}
            </button>
          ))}
        </div>
        {!results.length && (
          <Empty
            icon={Search}
            heading={
              query ? t('No results found', '找不到結果') : t('Nothing to search yet', '目前沒有項目')
            }
          >
            <p>
              {query
                ? t('Try a course code or a shorter phrase.', '請嘗試課號或更短的關鍵字。')
                : t('Add a course or task to get started.', '請先新增課程或待辦事項。')}
            </p>
          </Empty>
        )}
      </div>
    </>
  )
}
export function Notifications() {
  const { t, unread, readNews, update, navigate, board } = useApp()
  return (
    <>
      <DialogHeader heading={t('Notifications', '通知')} />
      <div className="dialog-body notifications">
        {!!unread.length && (
          <button
            className="link"
            onClick={() =>
              update((b) => ({ ...b, announcements: b.announcements.map((a) => ({ ...a, read: true })) }))
            }
          >
            <CheckCheck size={16} />
            {t('Mark all read', '全部標為已讀')}
          </button>
        )}
        {unread.map((post) => (
          <NewsRow key={post.id} post={post} />
        ))}
        {!unread.length && (
          <Empty icon={Bell} heading={t('No unread announcements', '沒有未讀公告')}>
            {board.announcements.length > 0 && (
              <button className="link" onClick={() => readNews(board.announcements[0].id)}>
                {t('Read latest announcement', '閱讀最新公告')}
              </button>
            )}
          </Empty>
        )}
      </div>
      <div className="form-bottom">
        <button className="link" onClick={() => navigate('announcements')}>
          {t('All announcements', '所有公告')}
          <ArrowRight size={16} />
        </button>
      </div>
    </>
  )
}
