import { coverArt } from '../lib/assets'
import { useId, useRef, useState } from 'react'
import type { ReactNode, ButtonHTMLAttributes } from 'react'
import {
  ArrowRight,
  ArrowUpRight,
  BookOpen,
  Check,
  ChevronDown,
  Clock3,
  ExternalLink as ExternalIcon,
  MapPin,
  Megaphone,
  Star,
  X,
} from 'lucide-react'
import type { LucideIcon } from 'lucide-react'
import { safeLink } from '../lib/model'
import type { Course, Task, Announcement, EventItem } from '../lib/model'
import { dayOf, eventTime, formatDay, relativeDay, timeAgo, timeOf } from '../lib/time'
import { useApp } from '../state'

export function IconButton({
  icon: Icon,
  label,
  className = '',
  size = 19,
  ...rest
}: { icon: LucideIcon; label: string; size?: number } & ButtonHTMLAttributes<HTMLButtonElement>) {
  return (
    <button type="button" aria-label={label} title={label} className={'icon-btn ' + className} {...rest}>
      <Icon size={size} />
    </button>
  )
}
export function Empty({
  icon: Icon = BookOpen,
  heading,
  children,
}: {
  icon?: LucideIcon
  heading: string
  children?: ReactNode
}) {
  return (
    <div className="empty">
      <Icon aria-hidden size={28} strokeWidth={1.6} />
      <strong>{heading}</strong>
      {children}
    </div>
  )
}
export function SectionTitle({
  heading,
  children,
  action,
  more,
}: {
  heading: string
  children?: ReactNode
  action?: () => void
  more?: string
}) {
  const { t } = useApp()
  return (
    <div className="section-title">
      <h2>{heading}</h2>
      {children}
      {action && (
        <button
          className="link"
          onClick={action}
          aria-label={more || t('View all', '查看全部') + ' · ' + heading}
        >
          {more || t('View all', '查看全部')}
          <ArrowRight size={16} />
        </button>
      )}
    </div>
  )
}
export function SelectBox({
  value,
  onChange,
  label,
  children,
  className = '',
}: {
  value: string
  onChange: (v: string) => void
  label: string
  children: ReactNode
  className?: string
}) {
  return (
    <div className={'select-wrap ' + className}>
      <select aria-label={label} value={value} onChange={(e) => onChange(e.target.value)}>
        {children}
      </select>
      <ChevronDown size={16} />
    </div>
  )
}
export function FilterTabs<T extends string>({
  tabs,
  value,
  set,
  label,
}: {
  tabs: [T, string, number?][]
  value: T
  set: (v: T) => void
  label: string
}) {
  return (
    <div role="group" aria-label={label} className="tabs">
      {tabs.map(([key, text, count]) => (
        <button key={key} aria-pressed={key === value} onClick={() => set(key)}>
          {text}
          {count !== undefined && <span>{count}</span>}
        </button>
      ))}
    </div>
  )
}
export function CourseFilter({ value, onChange }: { value: string; onChange: (v: string) => void }) {
  const { t, title, board } = useApp()
  return (
    <SelectBox label={t('Filter by course', '依課程篩選')} value={value} onChange={onChange}>
      <option value="">{t('All courses', '全部課程')}</option>
      {board.courses.map((c) => (
        <option key={c.id} value={c.id}>
          {title(c)}
        </option>
      ))}
    </SelectBox>
  )
}
export function CourseTag({ course, plain = false }: { course?: Course; plain?: boolean }) {
  const { t, title } = useApp()
  return (
    <span className={'course-tag ' + (plain ? 'plain ' : '') + (course?.cover || 'personal')}>
      <i className="color-dot" />
      <span className="ellip">{course ? title(course) : t('Personal', '個人')}</span>
    </span>
  )
}
export function CourseCard({ course }: { course: Course }) {
  const { title, navigate, teacher, t, pin } = useApp()
  const favorite = course.pinned
    ? t('Remove from favorites', '從最愛移除')
    : t('Add to favorites', '加入最愛')
  return (
    <article className={'course-card panel ' + course.cover} data-course-id={course.id}>
      <button className="course-content" onClick={() => navigate('course', course.id)}>
        <div className="cover">
          <img src={coverArt(course.cover)} alt="" draggable={false} />
        </div>
        <div className="course-info">
          <div className="course-code ellip">{course.code}</div>
          <h3 className="ellip" title={title(course)}>
            {title(course)}
          </h3>
          <div className="teacher ellip">{teacher(course) || t('View course', '查看課程')}</div>
        </div>
      </button>
      <button
        className="favorite"
        aria-pressed={course.pinned}
        onClick={() => pin(course)}
        title={favorite}
        aria-label={favorite + ' · ' + title(course)}
      >
        <Star size={16} fill={course.pinned ? 'currentColor' : 'none'} />
      </button>
    </article>
  )
}
export function NewsRow({ post, full = false }: { post: Announcement; full?: boolean }) {
  const { courseById, title, body, now, lang, readNews, teacher, t } = useApp()
  const course = courseById(post.courseId)
  return (
    <button className={'news-row ' + course?.cover} onClick={() => readNews(post.id)}>
      <span className="news-icon">
        <Megaphone size={19} strokeWidth={1.85} />
      </span>
      <span className="news-text">
        <strong className={full ? '' : 'ellip'}>{title(post)}</strong>
        <span className="muted news-course ellip">
          {course && title(course)}
          {full && course && teacher(course) ? ' · ' + teacher(course) : ''}
        </span>
        {full && <span className="news-excerpt">{body(post)}</span>}
      </span>
      <span className="post-time">
        <span>{timeAgo(post.posted, now, lang)}</span>
        {!post.read && <i aria-label={t('Unread', '未讀')} className="unread-dot" />}
      </span>
    </button>
  )
}
export function DueLabel({ task }: { task: Task }) {
  const { lang, now, today, t } = useApp()
  const day = dayOf(task.due)
  if (!day) return <span className="due">{t('No due date', '無截止日期')}</span>
  const urgent = task.due < now && !task.done
  return (
    <span className={'due ' + (urgent ? 'late' : day === today && !task.done ? 'today' : '')}>
      <Clock3 size={14} />
      {urgent ? t('Overdue · ', '已逾期 · ') : ''}
      {relativeDay(day, today, lang)}
      {', ' + timeOf(task.due)}
    </span>
  )
}
export function TaskRow({ task, compact = false }: { task: Task; compact?: boolean }) {
  const { toggleTask, t, title, open, courseById } = useApp()
  return (
    <div className={'task-row' + (compact ? ' compact' : '') + (task.done ? ' complete' : '')}>
      <label
        className="check-wrap"
        title={
          task.submitted
            ? t('Submitted on NTU COOL', '已於 NTU COOL 繳交')
            : task.done
              ? t('Reopen', '重新開啟')
              : t('Complete', '標為完成')
        }
      >
        <input
          type="checkbox"
          checked={task.done}
          disabled={task.submitted}
          aria-label={title(task)}
          onChange={() => toggleTask(task)}
        />
        <span className="checker">{task.done && <Check size={14} strokeWidth={3} />}</span>
      </label>
      <button className="task-content" onClick={() => open({ kind: 'task', id: task.id })}>
        <span className="task-main">
          <strong>{title(task)}</strong>
          {task.sourceDue !== undefined && (
            <span className="personal-date">{t('Personal deadline', '自訂截止日期')}</span>
          )}
          <CourseTag plain course={courseById(task.courseId)} />
        </span>
        <span className="task-meta">
          {task.submitted && <span className="submitted">{t('Submitted', '已繳交')}</span>}
          <DueLabel task={task} />
        </span>
      </button>
    </div>
  )
}
export function EventRow({ event, showDate = false }: { event: EventItem; showDate?: boolean }) {
  const { lang, title, courseById, open } = useApp()
  const room = lang === 'zh' && event.roomZh ? event.roomZh : event.room
  const course = courseById(event.courseId)
  return (
    <button
      className={'event-row ' + (course?.cover || 'personal')}
      onClick={() => open({ kind: 'event', id: event.id, date: dayOf(event.start) })}
    >
      <span className="event-bar" />
      <span className="event-main">
        <strong>{title(event)}</strong>
        <span className="event-detail">
          {showDate && formatDay(event.start, lang, 'weekday') + ' · '}
          {eventTime(event, lang)}
        </span>
      </span>
      {room && (
        <span className="event-place">
          <MapPin size={13} />
          <span>{room}</span>
        </span>
      )}
    </button>
  )
}
export function ExternalLink({
  url,
  children,
  className = 'btn secondary',
}: {
  url?: string
  children: ReactNode
  className?: string
}) {
  const link = safeLink(url)
  if (!link) return null
  return (
    <a className={className} target="_blank" rel="noopener noreferrer" href={link}>
      {children}
      <ExternalIcon size={16} />
    </a>
  )
}
export function CourseJump({ id }: { id: string }) {
  const { courseById, navigate } = useApp()
  const course = courseById(id)
  if (!course) return <CourseTag plain />
  return (
    <button className="course-jump" onClick={() => navigate('course', id)}>
      <CourseTag course={course} />
      <ArrowUpRight size={14} />
    </button>
  )
}
export function ConfirmAction({
  button,
  confirm,
  detail,
  action,
}: {
  button: string
  confirm: string
  detail: string
  action: () => void
}) {
  const { t } = useApp()
  const [checking, setChecking] = useState(false)
  const ref = useRef<HTMLDivElement>(null)
  const id = useId()
  return checking ? (
    <div role="group" aria-labelledby={id} ref={ref} className="confirm-area">
      <p id={id}>{detail}</p>
      <div className="btns">
        <button type="button" className="btn danger" onClick={action}>
          {confirm}
        </button>
        <button type="button" className="btn secondary" onClick={() => setChecking(false)}>
          {t('Cancel', '取消')}
        </button>
      </div>
    </div>
  ) : (
    <button
      type="button"
      className="link danger-link"
      onClick={() => {
        setChecking(true)
        requestAnimationFrame(() => {
          ref.current?.scrollIntoView({ block: 'nearest' })
          ref.current?.querySelector('button')?.focus()
        })
      }}
    >
      {button}
    </button>
  )
}
export function DialogHeader({ heading, children }: { heading: string; children?: ReactNode }) {
  const { t, close } = useApp()
  return (
    <div className="dialog-header">
      <h2 id="dialog-heading">{heading}</h2>
      {children}
      <IconButton label={t('Close', '關閉')} icon={X} onClick={close} />
    </div>
  )
}
