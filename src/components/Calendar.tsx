import { useEffect, useState } from 'react'
import {
  CalendarPlus,
  ChevronUp,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  Download,
  FileDown,
  Plus,
  Upload,
} from 'lucide-react'
import { useApp } from '../state'
import { dayOf, eventsOn, formatDay, monthDays, moveDay, moveMonth, week } from '../lib/time'
import { CourseFilter, IconButton } from './Common'
import { downloadCalendar } from '../lib/calendar'

export function calendarDate(param: string, today: string) {
  if (param === 'todos') return ''
  return /^(19|20|21|22)\d{2}-\d{2}-\d{2}$/.test(param) &&
    Number.isFinite(Date.parse(param)) &&
    new Date(param).toISOString().startsWith(param)
    ? param
    : today
}

type CalendarProps = {
  filter: string
  change: (value: string) => void
  selected: string
  addTask: () => void
}

export function TaskCalendar({ filter, change, selected, addTask }: CalendarProps) {
  const { t, today, now, navigate, lang, board, open, workspace, notify } = useApp()
  const [expanded, setExpanded] = useState(!!selected)
  const [browsing, setBrowsing] = useState('')
  const anchor = selected || browsing || today
  const [focusDay, setFocusDay] = useState('')
  const dates = expanded ? monthDays(anchor) : week(anchor)
  const events = board.events.filter((e) => !filter || e.courseId === filter)
  const tasks = board.tasks.filter((it) => !filter || it.courseId === filter)
  const todos = tasks.filter((task) => !task.done)
  const counts = new Map<string, { total: number; open: number; late: boolean }>()
  for (const task of tasks) {
    if (!task.due) continue
    const day = dayOf(task.due)
    const mark = counts.get(day) ?? { total: 0, open: 0, late: false }
    mark.total++
    if (!task.done) {
      mark.open++
      if (task.due < now) mark.late = true
    }
    counts.set(day, mark)
  }

  const select = (day: string) => {
    setBrowsing(day || anchor)
    if (day) navigate('calendar', day)
    else navigate('assignments')
  }
  const shift = (delta: number) => {
    const next = expanded ? moveMonth(anchor, delta) : moveDay(anchor, delta * 7)
    if (selected) select(next)
    else setBrowsing(next)
  }
  useEffect(() => {
    if (focusDay) {
      document.getElementById('date-' + focusDay)?.focus({ preventScroll: true })
      setFocusDay('')
    }
  }, [focusDay])
  const exportIcs = (onlyTasks = false) => {
    try {
      downloadCalendar(
        { ...board, events, tasks: onlyTasks ? todos : tasks.filter((task) => task.due) },
        lang,
        onlyTasks,
      )
      notify(t('Calendar exported', '已匯出行事曆'))
    } catch {
      notify(t('Could not export calendar', '無法匯出行事曆'))
    }
  }
  return (
    <>
      <div className="toolbar cal-toolbar">
        <div className="btns">
          <CourseFilter value={filter} onChange={change} />
          {workspace !== 'connected' && (
            <IconButton
              icon={Upload}
              className="small-tool"
              label={t('Import calendar', '匯入行事曆')}
              onClick={() => open({ kind: 'import' })}
            />
          )}
          <IconButton
            icon={Download}
            className="small-tool"
            label={t('Export calendar', '匯出行事曆')}
            disabled={!events.length && !counts.size}
            onClick={() => exportIcs()}
          />
          <IconButton
            icon={FileDown}
            className="small-tool"
            label={t('Export to-dos (.ics)', '匯出待辦 (.ics)')}
            disabled={!todos.length}
            onClick={() => exportIcs(true)}
          />
        </div>
        <div className="tool-actions">
          <button
            className="btn secondary"
            aria-label={t('Add event', '新增行程')}
            title={t('Add event', '新增行程')}
            onClick={() => open({ kind: 'edit-event', date: selected || today, courseId: filter })}
          >
            <CalendarPlus size={17} /> <span>{t('Add event', '新增行程')}</span>
          </button>
          <button className="btn primary" onClick={addTask}>
            <Plus size={17} /> {t('Add task', '新增待辦事項')}
          </button>
        </div>
      </div>
      <section className={'panel month-panel task-calendar' + (expanded ? ' expanded' : '')}>
        <div className="month-top">
          <h2 aria-live="polite">
            <button
              onClick={() => setExpanded(!expanded)}
              aria-expanded={expanded}
              aria-label={
                (expanded ? t('Collapse calendar', '收合行事曆') : t('Expand calendar', '展開行事曆')) +
                ' · ' +
                formatDay(anchor, lang, 'month')
              }
            >
              <span className="long-month">{formatDay(anchor, lang, 'month')}</span>
              <span className="short-month">{formatDay(anchor, lang, 'shortMonth')}</span>
              {expanded ? <ChevronUp size={17} /> : <ChevronDown size={17} />}
            </button>
          </h2>
          <div className="btns">
            <button className="btn secondary" onClick={() => select(today)}>
              {t('Today', '今天')}
            </button>
            <IconButton
              icon={ChevronLeft}
              label={expanded ? t('Previous month', '上個月') : t('Previous week', '上一週')}
              onClick={() => shift(-1)}
            />
            <IconButton
              icon={ChevronRight}
              label={expanded ? t('Next month', '下個月') : t('Next week', '下一週')}
              onClick={() => shift(1)}
            />
          </div>
        </div>
        <div
          className="month-grid"
          role="group"
          aria-label={expanded ? t('Month calendar', '月曆') : t('Week calendar', '週曆')}
        >
          {dates.slice(0, 7).map((d) => (
            <div className="weekday" key={d}>
              {formatDay(d, lang, 'week')}
            </div>
          ))}
          {dates.map((day) => {
            const tasks = counts.get(day)
            const eventsCount = eventsOn(events, day).length
            return (
              <button
                key={day}
                id={'date-' + day}
                aria-pressed={day === selected}
                aria-current={day === today ? 'date' : undefined}
                className={
                  'month-day' + (expanded && anchor.slice(0, 7) !== day.slice(0, 7) ? ' outside' : '')
                }
                tabIndex={day === anchor ? 0 : -1}
                onClick={() => select(selected === day ? '' : day)}
                onKeyDown={(e) => {
                  const offset: Record<string, number> = {
                    ArrowLeft: -1,
                    ArrowRight: 1,
                    ArrowUp: -7,
                    ArrowDown: 7,
                  }
                  if (offset[e.key]) {
                    e.preventDefault()
                    const next = moveDay(day, offset[e.key])
                    select(next)
                    setFocusDay(next)
                  }
                }}
              >
                <span className="sr-only">
                  {formatDay(day, lang, 'full')}
                  {tasks && ' · ' + tasks.total + t(tasks.total === 1 ? ' task' : ' tasks', ' 項待辦')}
                  {tasks?.late && t(', overdue', '，有逾期項目')}
                  {tasks?.open === 0 && t(', all complete', '，已全數完成')}
                  {eventsCount > 0 &&
                    ' · ' + eventsCount + t(eventsCount === 1 ? ' event' : ' events', ' 個行程')}
                </span>
                <b aria-hidden>{Number(day.slice(-2))}</b>
                <span className="day-markers" aria-hidden>
                  {tasks && (
                    <span className={'due-count' + (tasks.late ? ' late' : !tasks.open ? ' finished' : '')}>
                      {tasks.total > 99 ? '99+' : tasks.total}
                    </span>
                  )}
                  {eventsCount > 0 && <i className="event-mark" />}
                </span>
              </button>
            )
          })}
        </div>
        <div className="calendar-key">
          <span>
            <i className="due-count" />
            {t('Tasks due', '到期待辦')}
          </span>
          <span>
            <i className="due-count late" />
            {t('Late', '逾期')}
          </span>
          <span>
            <i className="event-mark" />
            {t('Events', '行程')}
          </span>
        </div>
      </section>
    </>
  )
}
