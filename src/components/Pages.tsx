import { coverArt } from '../lib/assets'
import { useState } from 'react'
import type { ReactNode } from 'react'
import {
  ArrowDown,
  ArrowLeft,
  ArrowUp,
  ArrowUpRight,
  Bookmark,
  CalendarDays,
  ChartNoAxesColumn,
  CheckCheck,
  CircleCheck,
  Edit3,
  Megaphone,
  Pencil,
  Plus,
  Search,
  Star,
} from 'lucide-react'
import { useApp } from '../state'
import { courseRoot, portal } from '../lib/model'
import type { Course, Grade, TaskFilter } from '../lib/model'
import { byDeadline, dayOf, eventsOn, formatDay, nextEvent, taskSort } from '../lib/time'
import {
  CourseFilter,
  Empty,
  EventRow,
  ExternalLink,
  FilterTabs,
  IconButton,
  NewsRow,
  SectionTitle,
  TaskRow,
} from './Common'
import { calendarDate, TaskCalendar } from './Calendar'
import { CourseGrid } from './CourseGrid'

function CourseList() {
  const { board, title, teacher, t, open } = useApp()
  const [query, search] = useState('')
  const [filter, setFilter] = useState<'all' | 'favorites'>('all')
  const items = board.courses.filter(
    (c) =>
      (filter === 'all' || c.pinned) &&
      [title(c), c.title, c.titleZh, c.code, teacher(c)]
        .join(' ')
        .toLowerCase()
        .includes(query.trim().toLowerCase()),
  )
  return (
    <>
      <div className="toolbar">
        <FilterTabs
          tabs={[
            ['all', t('All courses', '全部課程'), board.courses.length],
            ['favorites', t('Favorites', '我的最愛')],
          ]}
          value={filter}
          set={setFilter}
          label={t('Course view', '課程檢視')}
        />
        <div className="tool-actions">
          <label className="search-input">
            <Search size={17} />
            <input
              type="search"
              value={query}
              onChange={(e) => search(e.target.value)}
              aria-label={t('Search courses', '搜尋課程')}
              placeholder={t('Search courses', '搜尋課程')}
            />
          </label>
          <button className="btn primary" onClick={() => open({ kind: 'edit-course' })}>
            <Plus size={17} />
            {t('Add course', '新增課程')}
          </button>
        </div>
      </div>
      {items.length ? (
        <CourseGrid items={items} enabled={!query.trim() && filter === 'all'} />
      ) : (
        <div className="panel">
          <Empty
            heading={
              query
                ? t('No courses found', '找不到課程')
                : filter === 'favorites'
                  ? t('No favorites yet', '尚未加入最愛')
                  : t('Your course list is empty', '目前沒有課程')
            }
          >
            {query ? (
              <button className="link" onClick={() => search('')}>
                {t('Clear search', '清除搜尋')}
              </button>
            ) : filter === 'favorites' ? (
              <button className="link" onClick={() => setFilter('all')}>
                {t('Choose a course to star', '將課程設為最愛')}
              </button>
            ) : (
              <button className="link" onClick={() => open({ kind: 'import' })}>
                {t('Import your NTU COOL calendar', '匯入 NTU COOL 行事曆')}
              </button>
            )}
          </Empty>
        </div>
      )}
    </>
  )
}

function Assignments({ course }: { course?: Course }) {
  const { board, t, open, now, profile, setProfile, route, today, lang, navigate } = useApp()
  const selected = !course && route.page === 'calendar' ? calendarDate(route.param, today) : ''
  const [filter, setFilter] = useState(course?.id || '')
  const [status, setStatus] = useState<TaskFilter>('todo')
  const sort = selected ? 'day' : status
  const latest = profile.latestFirst?.[sort] ?? (sort === 'past' || sort === 'done')
  const tasks = board.tasks.filter((it) => !filter || it.courseId === filter).sort(byDeadline(latest))
  const todo = tasks.filter((it) => !it.done)
  const complete = tasks.filter((it) => it.done)
  const due = selected ? tasks.filter((task) => dayOf(task.due) === selected) : []
  const events = selected
    ? eventsOn(
        board.events.filter((event) => !filter || filter === event.courseId),
        selected,
      )
    : []
  const active = status === 'todo' ? todo : tasks
  function addTask() {
    setStatus('todo')
    open({ kind: 'edit-task', date: selected || undefined, courseId: filter })
  }
  const past = {
    key: 'past',
    title: status === 'todo' ? t('Overdue', '已逾期') : t('Past deadlines', '已截止'),
    tasks: active.filter((it) => it.due && it.due < now),
  }
  const upcoming = {
    key: 'due',
    title: t('Upcoming', '即將到期'),
    tasks: active.filter((it) => it.due >= now),
  }
  const groups = (
    status === 'done'
      ? [{ key: 'done', title: t('Completed', '已完成'), tasks: complete }]
      : status === 'past'
        ? [past]
        : [
            ...(latest ? [upcoming, past] : [past, upcoming]),
            {
              key: 'undated',
              title: t('No due date', '未設定截止日期'),
              tasks: active.filter((it) => !it.due),
            },
          ]
  ).filter((g) => g.tasks.length)
  return (
    <>
      {!course && <TaskCalendar filter={filter} change={setFilter} selected={selected} addTask={addTask} />}
      <div className="toolbar">
        {selected ? (
          <div className="selected-day">
            <h2>{formatDay(selected, lang, 'medium')}</h2>
            <button className="link" onClick={() => navigate('assignments')}>
              {t('All dates', '全部日期')}
            </button>
          </div>
        ) : (
          <FilterTabs<TaskFilter>
            label={t('Assignment status', '作業狀態')}
            tabs={[
              ['todo', t('To do', '待辦'), todo.length],
              ['past', t('Past', '已截止')],
              ['done', t('Completed', '已完成'), complete.length],
              ['all', t('All', '全部')],
            ]}
            value={status}
            set={setStatus}
          />
        )}
        <div className="tool-actions task-actions">
          <button
            className="btn secondary"
            title={t('Sort by due time', '依截止時間排序')}
            aria-label={latest ? t('Latest first', '由晚到早') : t('Earliest first', '由早到晚')}
            onClick={() =>
              setProfile((p) => ({
                ...p,
                latestFirst: { ...p.latestFirst, [sort]: !latest },
              }))
            }
          >
            {latest ? <ArrowDown size={17} /> : <ArrowUp size={17} />}
            <span>{latest ? t('Latest first', '由晚到早') : t('Earliest first', '由早到晚')}</span>
          </button>
          {course && (
            <button className="btn primary" onClick={addTask}>
              <Plus size={17} />
              {t('Add task', '新增待辦事項')}
            </button>
          )}
        </div>
      </div>
      {selected ? (
        <section className="panel agenda">
          {!!due.length && (
            <>
              <SectionTitle heading={t('Tasks due', '到期待辦')}>
                <span className="count">{due.length}</span>
              </SectionTitle>
              {due.map((task) => (
                <TaskRow task={task} key={task.id} />
              ))}
            </>
          )}
          {!!events.length && (
            <>
              <SectionTitle heading={t('Events', '行程')}>
                <span className="count">{events.length}</span>
              </SectionTitle>
              {events.map((event) => (
                <EventRow event={event} key={event.id} />
              ))}
            </>
          )}
          {!events.length && !due.length && (
            <Empty icon={CalendarDays} heading={t('Nothing scheduled', '今天沒有行程')} />
          )}
        </section>
      ) : (
        <>
          {groups.map((g) => (
            <section key={g.key} className="task-section">
              <SectionTitle heading={g.title}>
                <span className="count">{g.tasks.length}</span>
              </SectionTitle>
              <div className="panel list-panel">
                {g.tasks.map((task) => (
                  <TaskRow task={task} key={task.id} />
                ))}
              </div>
            </section>
          ))}
          {!groups.length && (
            <div className="panel">
              <Empty
                icon={CircleCheck}
                heading={
                  status === 'past'
                    ? t('No past deadlines', '沒有已截止的待辦')
                    : status === 'done'
                      ? t('No completed tasks', '尚未完成任何事項')
                      : t('No open tasks', '沒有待辦事項')
                }
              >
                <p>
                  {status === 'past'
                    ? t(
                        'Includes open and completed tasks with past deadlines.',
                        '包含已截止的待辦與已完成事項。',
                      )
                    : status === 'todo'
                      ? t('New deadlines will appear here.', '新的截止日期將顯示於此。')
                      : t('Tasks you finish will appear here.', '已完成的事項將顯示於此。')}
                </p>
              </Empty>
            </div>
          )}
        </>
      )}
      {selected && (
        <p className="timezone-note">
          {t('All times are in Taipei (UTC+8).', '所有時間皆為臺北時間 (UTC+8)。')}
        </p>
      )}
      <p className="footnote">
        {t(
          'Checking a task marks it done in this planner. Submit coursework through NTU COOL.',
          '勾選會將此計畫表中的作業標示為完成。請至 NTU COOL 平臺繳交作業。',
        )}
      </p>
    </>
  )
}

type NewsTab = 'all' | 'unread' | 'saved'
function Announcements({ course }: { course?: Course }) {
  const { t, board, saveNews, update, notify } = useApp()
  const [filter, setFilter] = useState(course?.id || '')
  const [tab, setTab] = useState<NewsTab>('all')
  const all = board.announcements.filter((post) => !filter || post.courseId === filter)
  const count = all.filter((post) => !post.read).length
  const posts = all.filter((post) => tab === 'all' || (tab === 'unread' ? !post.read : post.saved))
  const mark = () => {
    update((data) => ({
      ...data,
      announcements: data.announcements.map((post) =>
        !filter || post.courseId === filter ? { ...post, read: true } : post,
      ),
    }))
    notify(t('Announcements marked as read', '公告已標為已讀'))
  }
  return (
    <>
      <div className="toolbar">
        <FilterTabs<NewsTab>
          label={t('Announcement view', '公告檢視')}
          tabs={[
            ['all', t('All', '全部')],
            ['unread', t('Unread', '未讀'), count],
            ['saved', t('Saved', '已儲存')],
          ]}
          value={tab}
          set={setTab}
        />
        <div className="tool-actions">
          {!course && <CourseFilter value={filter} onChange={setFilter} />}
          {count > 0 && (
            <button className="btn secondary" onClick={mark}>
              <CheckCheck size={17} />
              {t('Mark all read', '全部標為已讀')}
            </button>
          )}
        </div>
      </div>
      <section className="panel list-panel">
        {posts.map((post) => (
          <div key={post.id} className="announcement-line">
            <NewsRow post={post} full />
            <IconButton
              icon={Bookmark}
              className={post.saved ? 'bookmark selected' : 'bookmark'}
              aria-pressed={post.saved}
              onClick={() => saveNews(post.id)}
              label={
                post.saved ? t('Unsave announcement', '取消儲存公告') : t('Save announcement', '儲存公告')
              }
            />
          </div>
        ))}
        {!posts.length && (
          <Empty
            icon={Megaphone}
            heading={
              tab === 'unread'
                ? t('All caught up', '已讀完所有公告')
                : tab === 'saved'
                  ? t('No saved announcements', '沒有已儲存公告')
                  : t('No announcements yet', '尚無公告')
            }
          >
            {tab === 'all' ? (
              <ExternalLink url={course?.url || portal}>{t('Open NTU COOL', '開啟 NTU COOL')}</ExternalLink>
            ) : (
              <button className="link" onClick={() => setTab('all')}>
                {t('All announcements', '所有公告')}
              </button>
            )}
          </Empty>
        )}
      </section>
    </>
  )
}

function GradeSummary({ course, items }: { course: Course; items: Grade[] }) {
  const { title, t, lang, open, navigate } = useApp()
  const name = title(course) || course.titleZh || course.code
  const parts = name.split(/\s*(?:[/／|｜]|[\r\n]+)\s*/)
  const han = (text: string) => /\p{Script=Han}/u.test(text)
  const bilingual =
    parts.length === 2 && han(parts[0]) !== han(parts[1]) && /[a-z]{3,}/i.test(parts[han(parts[0]) ? 1 : 0])
  const gradeName = bilingual
    ? parts[han(parts[0]) === (lang === 'zh') ? 0 : 1]
    : parts.length === 2 && parts[0] === parts[1]
      ? parts[0]
      : name
  const score = items.reduce((sum, it) => sum + it.score, 0)
  const total = items.reduce((sum, it) => sum + it.total, 0)
  return (
    <section className={'panel grade-panel ' + course.cover}>
      <div className="grade-top">
        <button className="grade-course" onClick={() => navigate('course', course.id)}>
          <strong>{gradeName}</strong>
          <ArrowUpRight size={16} />
        </button>
        <span>
          {Number(score.toFixed(2))} / {Number(total.toFixed(2))}{' '}
          <b>{Number(((score / total) * 100).toFixed(1))}%</b>
        </span>
      </div>
      <div className="grade-line" aria-hidden>
        <i style={{ width: Math.min(100, (score / total) * 100) + '%' }} />
      </div>
      {items.map((grade) => (
        <div className="grade-row" key={grade.id}>
          <span>
            <strong>{title(grade)}</strong>
            {grade.date && <span className="muted">{formatDay(grade.date, lang, 'medium')}</span>}
          </span>
          <span>
            {grade.score} / {grade.total}
          </span>
          {grade.source !== 'cool' && (
            <IconButton
              label={t('Edit grade', '編輯成績') + ' · ' + title(grade)}
              icon={Pencil}
              size={16}
              onClick={() => open({ kind: 'edit-grade', id: grade.id })}
            />
          )}
        </div>
      ))}
    </section>
  )
}
function Grades({ course }: { course?: Course }) {
  const { board, t, open } = useApp()
  const [filter, setFilter] = useState(course?.id || '')
  const list = board.courses.filter(
    (c) => (!filter || c.id === filter) && board.grades.some((g) => g.courseId === c.id),
  )
  return (
    <>
      <div className="toolbar">
        <h2 className="sr-only">{t('Grade overview', '成績總覽')}</h2>
        <div className="tool-actions grade-actions">
          {!course && <CourseFilter value={filter} onChange={setFilter} />}
          <button
            className="btn primary"
            onClick={() =>
              open({ kind: board.courses.length ? 'edit-grade' : 'edit-course', courseId: filter })
            }
          >
            <Plus size={17} />
            {board.courses.length ? t('Add grade', '新增成績') : t('Add course', '新增課程')}
          </button>
        </div>
      </div>
      <div className="grades-grid">
        {list.map((c) => (
          <GradeSummary
            course={c}
            key={c.id}
            items={board.grades
              .filter((it) => it.courseId === c.id)
              .sort((a, b) => b.date.localeCompare(a.date))}
          />
        ))}
      </div>
      {!list.length && (
        <div className="panel">
          <Empty icon={ChartNoAxesColumn} heading={t('No grades yet', '暫無成績')}>
            <ExternalLink url={course?.url || portal + '/grades'}>
              {t('Check on NTU COOL', '至 NTU COOL 查看')}
            </ExternalLink>
          </Empty>
        </div>
      )}
      <p className="footnote">
        {t(
          'Percentages use the total points shown here. Your instructor may weight assignments differently on NTU COOL.',
          '百分比依此處顯示的總分計算。教師可在 NTU COOL 設定不同的作業權重。',
        )}
      </p>
    </>
  )
}
function CourseLinks({ url }: { url: string }) {
  const { t } = useApp()
  const links = [
    ['modules', t('Modules', '單元')],
    ['files', t('Files', '檔案')],
    ['assignments/syllabus', t('Syllabus', '課程大綱')],
    ['announcements', t('Announcements', '公告')],
    ['grades', t('Official grades', '正式成績')],
  ]
  return (
    <section className="panel detail-section course-links">
      <h2>NTU COOL</h2>
      {links.map(([path, label]) => (
        <ExternalLink className="link" key={path} url={url + '/' + path}>
          {label}
        </ExternalLink>
      ))}
    </section>
  )
}

function CourseOverview({ course }: { course: Course }) {
  const { t, board, lang, open, today } = useApp()
  const site = courseRoot(course.url)
  const note = lang === 'zh' && course.notesZh ? course.notesZh : course.notes
  const events = board.events
    .filter((e) => e.courseId === course.id)
    .map((e) => nextEvent(e, today))
    .filter((e) => e.end >= today)
    .sort((a, b) => a.start.localeCompare(b.start))
  const tasks = board.tasks.filter((task) => task.courseId === course.id && !task.done).sort(taskSort)
  const posts = board.announcements.filter((post) => post.courseId === course.id)
  return (
    <div className="overview-grid">
      <div className="stack">
        {note && (
          <section className="panel detail-section">
            <h2>{t('About this course', '關於這門課')}</h2>
            <p className="rich-text">{note}</p>
          </section>
        )}
        <section className="panel detail-section">
          <SectionTitle heading={t('Upcoming tasks', '待辦事項')}>
            <IconButton
              label={t('Add task', '新增待辦事項')}
              icon={Plus}
              className="add-task"
              onClick={() => open({ kind: 'edit-task', courseId: course.id })}
            />
          </SectionTitle>
          {tasks.map((task) => (
            <TaskRow task={task} key={task.id} />
          ))}
          {!tasks.length && <p className="muted">{t('No open tasks', '沒有待辦事項')}</p>}
        </section>
        <section className="panel detail-section">
          <h2>{t('Recent announcements', '最新公告')}</h2>
          {posts.slice(0, 3).map((post) => (
            <NewsRow key={post.id} post={post} />
          ))}
          {!posts.length && <p className="muted">{t('No announcements yet', '尚無公告')}</p>}
        </section>
      </div>
      <div className="stack">
        <section className="panel detail-section course-schedule">
          <SectionTitle heading={t('Schedule', '課表')}>
            <IconButton
              label={t('Add event', '新增行程')}
              icon={Plus}
              className="add-task"
              onClick={() => open({ kind: 'edit-event', courseId: course.id })}
            />
          </SectionTitle>
          {events.slice(0, 6).map((event) => (
            <EventRow key={event.id} event={event} showDate />
          ))}
          {!events.length && (
            <Empty icon={CalendarDays} heading={t('No classes scheduled', '尚無上課時間')}>
              <button className="link" onClick={() => open({ kind: 'edit-event', courseId: course.id })}>
                {t('Add class time', '新增上課時間')}
              </button>
            </Empty>
          )}
        </section>
        {site && <CourseLinks url={site} />}
      </div>
    </div>
  )
}
type CourseView = 'overview' | 'assignments' | 'announcements' | 'grades'
function CoursePage() {
  const { courseById, route, t, title, teacher, pin, navigate, open } = useApp()
  const course = courseById(route.param)
  const [tab, setTab] = useState<CourseView>('overview')
  if (!course)
    return (
      <div className="panel">
        <Empty heading={t('Course unavailable', '找不到課程')}>
          <button className="link" onClick={() => navigate('courses')}>
            {t('Back to courses', '返回課程')}
          </button>
        </Empty>
      </div>
    )
  return (
    <>
      <button className="link back" onClick={() => navigate('courses')}>
        <ArrowLeft size={16} />
        {t('All courses', '全部課程')}
      </button>
      <section className={'course-hero panel ' + course.cover}>
        <img alt="" src={coverArt(course.cover)} />
        <div>
          <span className="course-code">{course.code}</span>
          <h1>{title(course)}</h1>
          <p>{teacher(course)}</p>
          <div className="btns">
            <button className="btn secondary" onClick={() => pin(course)}>
              <Star
                size={17}
                fill={course.pinned ? '#f6af22' : 'none'}
                color={course.pinned ? '#d99919' : 'currentColor'}
              />
              {course.pinned ? t('Favorited', '已加入最愛') : t('Favorite', '加入最愛')}
            </button>
            {course.source !== 'cool' && (
              <button
                className="btn secondary"
                onClick={() => open({ kind: 'edit-course', id: course.id })}
              >
                <Edit3 size={16} />
                {t('Edit course', '編輯課程')}
              </button>
            )}
            <ExternalLink url={course.url}>{t('Open course', '進入課程')}</ExternalLink>
          </div>
        </div>
      </section>
      <div className="course-tabs">
        <FilterTabs<CourseView>
          label={t('Course sections', '課程項目')}
          value={tab}
          set={setTab}
          tabs={[
            ['overview', t('Overview', '總覽')],
            ['assignments', t('Assignments', '作業')],
            ['announcements', t('Announcements', '公告')],
            ['grades', t('Grades', '成績')],
          ]}
        />
      </div>
      {tab === 'overview' ? (
        <CourseOverview course={course} />
      ) : tab === 'assignments' ? (
        <Assignments course={course} />
      ) : tab === 'announcements' ? (
        <Announcements course={course} />
      ) : (
        <Grades course={course} />
      )}
    </>
  )
}

export function Pages() {
  const { route, pageTitle } = useApp()
  const views: Partial<Record<typeof route.page, ReactNode>> = {
    courses: <CourseList />,
    course: <CoursePage />,
    assignments: <Assignments />,
    announcements: <Announcements />,
    grades: <Grades />,
    calendar: <Assignments />,
  }
  return (
    <div className={'inner-page page-' + route.page}>
      {route.page !== 'course' && <h1 className="inner-heading">{pageTitle(route.page)}</h1>}
      {views[route.page]}
    </div>
  )
}
