import { useState } from 'react'
import {
  ArrowRight,
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  CircleCheck,
  Clock3,
  Megaphone,
  Plus,
} from 'lucide-react'
import { useApp } from '../state'
import { courseCards } from '../lib/model'
import { CourseCard, Empty, EventRow, IconButton, NewsRow, SectionTitle, TaskRow } from './Common'
import { dayOf, eventsOn, formatDay, moveDay, taskSort, week } from '../lib/time'

function Greeting() {
  const { today, lang, now, board, name, workspace, t, open } = useApp()
  const hour = Number(now.slice(11, 13))
  const first = workspace === 'demo' && lang === 'zh' ? '柏宇' : name.trim().split(/\s+/)[0]
  const greet =
    hour < 12
      ? t('Good morning', '早安')
      : hour < 18
        ? t('Good afternoon', '午安')
        : t('Good evening', '晚安')
  const classes = eventsOn(board.events, today)
  const count = classes.length
  const assignments = board.tasks.filter(
    (task) => !task.done && task.due && dayOf(task.due) >= today && dayOf(task.due) <= moveDay(today, 6),
  ).length
  const isClass = classes.every((ev) => ev.courseId)
  const isEmpty = !board.courses.length && !board.tasks.length && !board.events.length
  return (
    <section className="welcome">
      <div className="welcome-art" aria-hidden />
      <div className="welcome-text">
        <div className="today-date">
          <CalendarDays size={16} />
          {formatDay(today, lang, 'full')}
        </div>
        <h1>
          {greet}
          {t(', ', '，')}
          {first}
          {t('!', '！')}{' '}
          <span className="wave" aria-hidden>
            👋
          </span>
        </h1>
        {isEmpty ? (
          <button className="link import-link" onClick={() => open({ kind: 'import' })}>
            {t('Import your NTU COOL calendar', '匯入 NTU COOL 行事曆')}
            <ArrowRight size={16} />
          </button>
        ) : (
          <>
            <p className="summary-wide">
              {lang === 'en' ? (
                <>
                  You have{' '}
                  <b>
                    {count || 'no'}{' '}
                    {isClass ? (count === 1 ? 'class' : 'classes') : count === 1 ? 'event' : 'events'}
                  </b>{' '}
                  today and{' '}
                  <b>
                    {assignments || 'no'} {assignments === 1 ? 'task' : 'tasks'}
                  </b>{' '}
                  due in the next 7 days.
                </>
              ) : (
                <>
                  今天有{' '}
                  <b>
                    {count} {isClass ? '堂課' : '個行程'}
                  </b>
                  ，未來七天有 <b>{assignments} 項作業</b>到期。
                </>
              )}
            </p>
            <p className="summary-short">
              {lang === 'en' ? (
                <>
                  <b>
                    {count}{' '}
                    {isClass ? (count === 1 ? 'class' : 'classes') : count === 1 ? 'event' : 'events'}
                  </b>{' '}
                  today ·{' '}
                  <b>
                    {assignments} {assignments === 1 ? 'task' : 'tasks'}
                  </b>{' '}
                  due within 7 days
                </>
              ) : (
                <>
                  今天{' '}
                  <b>
                    {count} {isClass ? '堂課' : '個行程'}
                  </b>{' '}
                  · 七天內 <b>{assignments} 項作業</b>到期
                </>
              )}
            </p>
          </>
        )}
      </div>
    </section>
  )
}

function TodaySchedule() {
  const { t, lang, today, board, navigate, open } = useApp()
  const [selected, select] = useState('')
  const date = selected || today
  const events = eventsOn(board.events, date)
  return (
    <section className="schedule">
      <SectionTitle heading={t('Schedule', '課表')}>
        <button className="link" onClick={() => navigate('calendar', date)}>
          {t('Calendar', '行事曆')}
          <ArrowRight size={16} />
        </button>
      </SectionTitle>
      <div className="panel schedule-panel">
        <div className="week-tools">
          <button className="month-trigger" onClick={() => navigate('calendar', date)}>
            {formatDay(date, lang, 'month')}
          </button>
          <div className="btns">
            {date !== today && (
              <button className="link small" onClick={() => select('')}>
                {t('Today', '今天')}
              </button>
            )}
            <IconButton
              icon={ChevronLeft}
              size={16}
              label={t('Previous week', '上一週')}
              onClick={() => select(moveDay(date, -7))}
            />
            <IconButton
              icon={ChevronRight}
              size={16}
              label={t('Next week', '下一週')}
              onClick={() => select(moveDay(date, 7))}
            />
          </div>
        </div>
        <div className="week">
          {week(date).map((day) => (
            <button
              key={day}
              aria-current={day === today ? 'date' : undefined}
              aria-pressed={day === date}
              onClick={() => select(day)}
            >
              <span className="sr-only">{formatDay(day, lang, 'full')}</span>
              <span aria-hidden>
                {lang === 'zh'
                  ? formatDay(day, lang, 'week').slice(-1)
                  : formatDay(day, lang, 'week').slice(0, 1)}
              </span>
              <b aria-hidden>{Number(day.slice(-2))}</b>
              <i className={eventsOn(board.events, day).length ? 'event-dot' : ''} />
            </button>
          ))}
        </div>
        <div className="day-list">
          {events.slice(0, 3).map((e) => (
            <EventRow event={e} key={e.id} />
          ))}
          {events.length > 3 && (
            <button className="link small" onClick={() => navigate('calendar', date)}>
              {t('View all events', '所有行程')} <ArrowRight size={14} />
            </button>
          )}
          {!events.length && (
            <Empty icon={Clock3} heading={t('No events scheduled', '尚無行程')}>
              <button className="link" onClick={() => open({ kind: 'edit-event', date })}>
                <Plus size={15} />
                {t('Add event', '新增行程')}
              </button>
            </Empty>
          )}
        </div>
      </div>
    </section>
  )
}

export function Home() {
  const { t, board, navigate, open } = useApp()
  const courses = courseCards(board.courses)
    .sort((a, b) => Number(b.pinned) - Number(a.pinned))
    .slice(0, 3)
  const tasks = board.tasks.filter((task) => !task.done).sort(taskSort)
  const posts = board.announcements.slice(0, 4)
  return (
    <>
      <Greeting />
      <div className="home-grid">
        <div className="home-primary">
          <section className="home-courses">
            <SectionTitle heading={t('My courses', '我的課程')} action={() => navigate('courses')} />
            {courses.length ? (
              <div className="course-grid">
                {courses.map((course) => (
                  <CourseCard key={course.id} course={course} />
                ))}
              </div>
            ) : (
              <div className="panel">
                <Empty heading={t('Add your first course', '加入第一門課程')}>
                  <button className="btn primary" onClick={() => open({ kind: 'edit-course' })}>
                    <Plus size={17} />
                    {t('Add course', '新增課程')}
                  </button>
                </Empty>
              </div>
            )}
          </section>
          <section className="home-posts">
            <SectionTitle
              heading={t('Recent announcements', '最新公告')}
              action={() => navigate('announcements')}
            />
            <div className="panel post-panel">
              {posts.map((post) => (
                <NewsRow post={post} key={post.id} />
              ))}
              {!posts.length && (
                <Empty icon={Megaphone} heading={t('No announcements yet', '尚無公告')}>
                  <button className="link" onClick={() => navigate('announcements')}>
                    {t('Check NTU COOL', '查看 NTU COOL')}
                  </button>
                </Empty>
              )}
            </div>
          </section>
        </div>
        <div className="home-secondary">
          <section className="home-tasks">
            <SectionTitle heading={t('To-do list', '待辦清單')}>
              {tasks.length > 0 && <span className="count">{tasks.length}</span>}
              <IconButton
                className="add-task"
                label={t('Add task', '新增待辦事項')}
                size={19}
                icon={Plus}
                onClick={() => open({ kind: 'edit-task' })}
              />
            </SectionTitle>
            <div className="panel todo-panel">
              {tasks.slice(0, 4).map((task) => (
                <TaskRow key={task.id} compact task={task} />
              ))}
              {!tasks.length && (
                <Empty icon={CircleCheck} heading={t('All caught up', '已全部完成')}>
                  <button className="link" onClick={() => open({ kind: 'edit-task' })}>
                    {t('Add a task', '新增待辦事項')}
                  </button>
                </Empty>
              )}
              <button className="link all-tasks" onClick={() => navigate('assignments')}>
                {t('View all tasks', '查看所有待辦事項')}
                <ArrowRight size={16} />
              </button>
            </div>
          </section>
          <TodaySchedule />
        </div>
      </div>
    </>
  )
}
