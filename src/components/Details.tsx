import { useState } from 'react'
import {
  Bookmark,
  CalendarDays,
  Check,
  CheckCircle2,
  Circle,
  Clock,
  Mail,
  MapPin,
  Pencil,
  Repeat,
  Trophy,
} from 'lucide-react'
import { useApp } from '../state'
import { dayOf, eventTime, formatDay, moveDay, timeOf } from '../lib/time'
import { ConfirmAction, CourseJump, DialogHeader, Empty, ExternalLink, IconButton } from './Common'

function Missing() {
  const { t } = useApp()
  return (
    <>
      <DialogHeader heading={t('Unavailable', '無法查看')} />
      <Empty heading={t('This item is no longer in your planner.', '計畫表中已無此項目。')} />
    </>
  )
}
export function TaskDetails({ id }: { id: string }) {
  const { board, t, lang, title, body, open, now, update, notify, toggleTask } = useApp()
  const task = board.tasks.find((it) => it.id === id)
  const [memo, setMemo] = useState(task?.memo || '')
  if (!task) return <Missing />
  const saveMemo = () => {
    update((b) => ({ ...b, tasks: b.tasks.map((it) => (it.id === id ? { ...it, memo } : it)) }))
    notify(t('Note saved', '已儲存備註'))
  }
  return (
    <>
      <DialogHeader heading={t('Task details', '待辦事項詳細資料')}>
        <IconButton
          icon={Pencil}
          size={18}
          label={
            task.source === 'cool'
              ? t('Edit planner deadline', '編輯計畫截止時間')
              : t('Edit task', '編輯待辦事項')
          }
          onClick={() => open({ kind: 'edit-task', id })}
        />
      </DialogHeader>
      <div className="dialog-body detail-view">
        <CourseJump id={task.courseId} />
        <h2>{title(task)}</h2>
        <div className="metadata">
          <span className={task.due && task.due < now && !task.done ? 'late' : ''}>
            <Clock size={16} />
            {task.due
              ? formatDay(task.due, lang, 'full') + ' · ' + timeOf(task.due)
              : t('No due date', '無截止日期')}
          </span>
          {task.points != null && (
            <span>
              <Trophy size={16} />
              {task.points}
              {t(' points', ' 分')}
            </span>
          )}
          {task.submitted && (
            <span className="submitted">
              <CheckCircle2 size={16} />
              {t('Submitted on NTU COOL', '已於 NTU COOL 繳交')}
            </span>
          )}
        </div>
        {task.sourceDue !== undefined && (
          <div className="notice warning">
            <div>
              <strong>{t('Personal deadline', '自訂截止日期')}</strong>
              <br />
              {task.source === 'cool'
                ? t('COOL deadline', 'COOL 期限')
                : t('Original date', '原始日期')} ·{' '}
              {task.sourceDue ? task.sourceDue.replace('T', ' ') : t('No due date', '無截止日期')}
            </div>
          </div>
        )}
        {body(task) && <p className="rich-text">{body(task)}</p>}
        <div className="note-editor">
          <label className="field">
            {t('My notes', '我的筆記')}
            <textarea
              value={memo}
              maxLength={12000}
              onChange={(e) => setMemo(e.target.value)}
              placeholder={t('Add a private note…', '加入私人筆記…')}
              rows={3}
            />
          </label>
          {memo !== (task.memo || '') && (
            <button className="btn secondary" onClick={saveMemo}>
              <Check size={16} />
              {t('Save note', '儲存筆記')}
            </button>
          )}
        </div>
        <p className="footnote">
          {t(
            'Completion is tracked here only. Use NTU COOL to submit your work.',
            '完成狀態僅供此計畫表使用，請至 NTU COOL 平臺繳交作業。',
          )}
        </p>
      </div>
      {(!task.submitted || task.url) && (
        <div className="form-bottom">
          <ExternalLink url={task.url}>{t('Open on NTU COOL', '在 NTU COOL 開啟')}</ExternalLink>
          {!task.submitted && (
            <button className="btn primary" onClick={() => toggleTask(task)}>
              {task.done ? <Circle size={17} /> : <CheckCircle2 size={17} />}
              {task.done ? t('Reopen task', '重新開啟') : t('Mark as done', '標為完成')}
            </button>
          )}
        </div>
      )}
    </>
  )
}

export function EventDetails({ id, date }: { id: string; date?: string }) {
  const { board, t, lang, title, body, open, update, close, notify } = useApp()
  const ev = board.events.find((it) => it.id === id)
  if (!ev) return <Missing />
  const room = lang === 'zh' && ev.roomZh ? ev.roomZh : ev.room
  const end = ev.allDay && ev.end.endsWith('T00:00') ? moveDay(ev.end, -1) : dayOf(ev.end)
  const multiDay = end > dayOf(ev.start)
  const editable = ev.source !== 'cool' && !multiDay
  const dateText = multiDay
    ? formatDay(ev.start, lang, 'medium') + ' – ' + formatDay(end, lang, 'medium')
    : formatDay(date || ev.start, lang, 'full')
  const remove = () => {
    update((b) => ({ ...b, events: b.events.filter((item) => item.id !== id) }))
    close()
    notify(t('Event removed from this planner', '已從計畫表移除行程'))
  }
  return (
    <>
      <DialogHeader heading={t('Event details', '行程詳細資料')} />
      <div className="dialog-body detail-view">
        <CourseJump id={ev.courseId} />
        <h2>{title(ev)}</h2>
        <div className="metadata">
          <span>
            <CalendarDays size={16} />
            {dateText}
          </span>
          <span>
            <Clock size={16} />
            {eventTime(ev, lang)}
          </span>
          {room && (
            <span>
              <MapPin size={16} />
              {room}
            </span>
          )}
          {ev.weeklyUntil && (
            <span>
              <Repeat size={16} />
              {t('Weekly until ', '每週重複至 ')}
              {formatDay(ev.weeklyUntil, lang, 'full')}
            </span>
          )}
        </div>
        {body(ev) && <p className="rich-text">{body(ev)}</p>}
        {ev.source === 'calendar' && !editable && (
          <div className="footnote">
            <ConfirmAction
              button={t('Remove event', '移除行程')}
              confirm={t('Remove', '移除')}
              detail={t('Remove this imported event from your planner?', '從計畫表移除這個已匯入的行程？')}
              action={remove}
            />
          </div>
        )}
      </div>
      {(editable || ev.url) && (
        <div className="form-bottom">
          <ExternalLink url={ev.url}>{t('Open on NTU COOL', '在 NTU COOL 開啟')}</ExternalLink>
          {editable && (
            <button className="btn primary" onClick={() => open({ kind: 'edit-event', id })}>
              <Pencil size={16} />
              {ev.weeklyUntil ? t('Edit weekly series', '編輯每週行程') : t('Edit event', '編輯行程')}
            </button>
          )}
        </div>
      )}
    </>
  )
}

export function NewsDetails({ id }: { id: string }) {
  const { board, teacher, t, title, body, lang, courseById, saveNews, markRead, close, notify } = useApp()
  const post = board.announcements.find((it) => it.id === id)
  if (!post) return <Missing />
  const course = courseById(post.courseId)
  return (
    <>
      <DialogHeader heading={t('Announcement', '課程公告')}>
        <IconButton
          icon={Bookmark}
          className={post.saved ? 'bookmark selected' : 'bookmark'}
          label={post.saved ? t('Unsave announcement', '取消儲存公告') : t('Save announcement', '儲存公告')}
          aria-pressed={post.saved}
          onClick={() => saveNews(id)}
        />
      </DialogHeader>
      <div className="dialog-body detail-view">
        <CourseJump id={post.courseId} />
        <h2>{title(post)}</h2>
        <div className="metadata">
          {course && teacher(course) && <b>{teacher(course)}</b>}
          <span>
            {formatDay(post.posted, lang, 'full')} · {timeOf(post.posted)}
          </span>
        </div>
        <p className="rich-text">{body(post)}</p>
      </div>
      <div className="form-bottom">
        <button
          className="btn secondary"
          onClick={() => {
            markRead(id, false)
            close()
            notify(t('Marked as unread', '已標為未讀'))
          }}
        >
          <Mail size={16} />
          {t('Mark unread', '標為未讀')}
        </button>
        <ExternalLink className="btn primary" url={post.url}>
          {t('Open on NTU COOL', '在 NTU COOL 開啟')}
        </ExternalLink>
      </div>
    </>
  )
}
