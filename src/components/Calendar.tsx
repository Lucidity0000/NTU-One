import { useEffect, useState } from 'react'
import { CalendarDays, ChevronLeft, ChevronRight, Download, Plus, Upload } from 'lucide-react'
import { useApp } from '../state'
import { dayOf, eventsOn, formatDay, monthDays, moveDay, moveMonth, taskSort } from '../lib/time'
import { CourseFilter, Empty, EventRow, IconButton, SectionTitle, TaskRow } from './Common'
import { downloadCalendar } from '../lib/calendar'

export function CalendarPage() {
  const { t, today, navigate, route, lang, board, courseById, title, open, workspace, notify } = useApp()
  const param = route.param
  const selected =
    /^(19|20|21|22)\d{2}-\d{2}-\d{2}$/.test(param) &&
    Number.isFinite(Date.parse(param)) &&
    new Date(param).toISOString().startsWith(param)
      ? param
      : today
  const [filter, setFilter] = useState('')
  const [focusDay, setFocusDay] = useState('')
  const dates = monthDays(selected)
  const events = board.events.filter((e) => !filter || e.courseId === filter)
  const tasks = board.tasks
    .filter((task) => task.due && (!filter || task.courseId === filter))
    .sort(taskSort)
  const list = eventsOn(events, selected)
  const due = tasks.filter((task) => dayOf(task.due) === selected)
  const select = (day: string) => {
    if (day !== selected) navigate('calendar', day)
  }
  useEffect(() => {
    if (focusDay) {
      document.getElementById('date-' + focusDay)?.focus({ preventScroll: true })
      setFocusDay('')
    }
  }, [focusDay])
  const exportIcs = () => {
    try {
      downloadCalendar({ ...board, events, tasks }, lang)
      notify(t('Calendar exported', '已匯出行事曆'))
    } catch {
      notify(t('Could not export calendar', '無法匯出行事曆'))
    }
  }
  return (
    <>
      <div className="toolbar cal-toolbar">
        <div className="btns">
          <CourseFilter value={filter} onChange={setFilter} />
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
            disabled={!events.length && !tasks.length}
            onClick={exportIcs}
          />
        </div>
        <div className="tool-actions">
          <button
            className="btn secondary"
            onClick={() => open({ kind: 'edit-task', date: selected, courseId: filter })}
          >
            <Plus size={17} />
            {t('Add task', '新增待辦事項')}
          </button>
          <button
            className="btn primary"
            onClick={() => open({ kind: 'edit-event', date: selected, courseId: filter })}
          >
            <Plus size={17} />
            {t('Add event', '新增行程')}
          </button>
        </div>
      </div>
      <div className="calendar-layout">
        <section className="panel month-panel">
          <div className="month-top">
            <h2 aria-live="polite">{formatDay(selected, lang, 'month')}</h2>
            <div className="btns">
              <button className="btn secondary" onClick={() => select(today)}>
                {t('Today', '今天')}
              </button>
              <IconButton
                icon={ChevronLeft}
                label={t('Previous month', '上個月')}
                onClick={() => select(moveMonth(selected, -1))}
              />
              <IconButton
                icon={ChevronRight}
                label={t('Next month', '下個月')}
                onClick={() => select(moveMonth(selected, 1))}
              />
            </div>
          </div>
          <div className="month-grid" role="group" aria-label={t('Month calendar', '月曆')}>
            {dates.slice(0, 7).map((d) => (
              <div className="weekday" key={d}>
                {formatDay(d, lang, 'week')}
              </div>
            ))}
            {dates.map((day) => {
              const slots = [...eventsOn(events, day), ...tasks.filter((task) => dayOf(task.due) === day)]
              return (
                <button
                  key={day}
                  id={'date-' + day}
                  aria-pressed={day === selected}
                  aria-current={day === today ? 'date' : undefined}
                  className={'month-day' + (selected.slice(0, 7) !== day.slice(0, 7) ? ' outside' : '')}
                  tabIndex={day === selected ? 0 : -1}
                  onClick={() => select(day)}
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
                    {formatDay(day, lang, 'full') + ' · ' + slots.length + t(' items', ' 項')}
                  </span>
                  <b aria-hidden>{Number(day.slice(-2))}</b>
                  <span className="day-slots">
                    {slots.slice(0, 2).map((item) => (
                      <span
                        key={item.id}
                        className={
                          'day-slot ' +
                          (courseById(item.courseId)?.cover || 'personal') +
                          ('done' in item && item.done ? ' finished' : '')
                        }
                        title={title(item)}
                      >
                        <span className="ellip">{title(item)}</span>
                      </span>
                    ))}
                    {slots.length > 2 && <span className="more-slots">+{slots.length - 2}</span>}
                  </span>
                </button>
              )
            })}
          </div>
        </section>
        <div className="stack">
          <section className="panel agenda">
            <SectionTitle heading={formatDay(selected, lang, 'medium')}>
              {selected === today && <span className="count">{t('Today', '今天')}</span>}
            </SectionTitle>
            {list.map((e) => (
              <EventRow event={e} key={e.id} />
            ))}
            {due.map((task) => (
              <TaskRow task={task} key={task.id} compact />
            ))}
            {!list.length && !due.length && (
              <Empty icon={CalendarDays} heading={t('Nothing scheduled', '今天沒有行程')}>
                <button
                  className="link"
                  onClick={() => open({ kind: 'edit-event', date: selected, courseId: filter })}
                >
                  {t('Add event', '新增行程')}
                </button>
              </Empty>
            )}
          </section>
          <p className="timezone-note">
            {t('All times are in Taipei (UTC+8).', '所有時間皆為臺北時間 (UTC+8)。')}
          </p>
        </div>
      </div>
    </>
  )
}
