import { coverArt } from '../lib/assets'
import { useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import { Check } from 'lucide-react'
import { useApp } from '../state'
import { covers, deleteCourse, newId, planDue, safeLink, upsert } from '../lib/model'
import type { Course, Cover, EventItem, Grade, ModalState, Task } from '../lib/model'
import { dayOf, moveDay, timeOf } from '../lib/time'
import { ConfirmAction, DialogHeader } from './Common'

type EditAction = Extract<ModalState, { kind: 'edit-course' | 'edit-task' | 'edit-event' | 'edit-grade' }>
type Save = (event: FormEvent<HTMLFormElement>) => void
function EditorForm({
  heading,
  onSave,
  onDelete,
  warning,
  error,
  children,
}: {
  heading: string
  onSave: Save
  onDelete?: (() => void) | false
  warning?: string
  error: string
  children: ReactNode
}) {
  const { t, close } = useApp()
  return (
    <>
      <DialogHeader heading={heading} />
      <form className="editor" onSubmit={onSave}>
        <div className="dialog-body stack">
          {children}
          {onDelete && (
            <ConfirmAction
              button={t('Delete', '刪除')}
              confirm={t('Delete permanently', '確認刪除')}
              detail={
                warning ||
                t(
                  'Delete this item from this planner? This cannot be undone.',
                  '確定從計畫表刪除此項目？刪除後無法復原。',
                )
              }
              action={onDelete}
            />
          )}
          {error && (
            <p role="alert" className="form-error">
              {error}
            </p>
          )}
        </div>
        <div className="form-bottom">
          <button type="button" className="btn secondary" onClick={close}>
            {t('Cancel', '取消')}
          </button>
          <button type="submit" className="btn primary">
            <Check size={17} />
            {t('Save', '儲存')}
          </button>
        </div>
      </form>
    </>
  )
}
function ClassSelect({
  current,
  required = false,
  onChange,
}: {
  current: string
  required?: boolean
  onChange?: (id: string) => void
}) {
  const { t, board, title } = useApp()
  return (
    <label className="field">
      {t('Course', '課程')}
      <select
        name="course"
        defaultValue={current}
        required={required}
        onChange={(e) => onChange?.(e.target.value)}
      >
        {!required && <option value="">{t('Personal', '個人')}</option>}
        {board.courses.map((course) => (
          <option key={course.id} value={course.id}>
            {title(course)}
          </option>
        ))}
      </select>
    </label>
  )
}
function useForm() {
  const { close, dismiss, t, notify } = useApp()
  const [error, setError] = useState('')
  function value(form: FormData, name: string) {
    return String(form.get(name) || '').trim()
  }
  function saved() {
    close()
    notify(t('Changes saved', '已儲存變更'))
  }
  function removed() {
    dismiss()
    notify(t('Deleted from the planner', '已從計畫表刪除'))
  }
  const titleError = () => setError(t('Enter a title.', '請填寫標題。'))
  return { value, error, setError, saved, removed, titleError }
}

export function CourseEditor({ action }: { action: EditAction }) {
  const { courseById, title, teacher, lang, t, board, route, navigate, update } = useApp()
  const course = courseById(action.id || '')
  const [cover, setCover] = useState<Cover>(course?.cover || covers[board.courses.length % covers.length])
  const { value, error, setError, saved, removed, titleError } = useForm()
  const save: Save = (e) => {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    const name = value(form, 'title')
    const code = value(form, 'code')
    if (!name) return titleError()
    if (!code) return setError(t('Enter a course code.', '請填寫課號。'))
    const url = value(form, 'url')
    if (url && !safeLink(url))
      return setError(
        t(
          'Use a link that begins with https://cool.ntu.edu.tw/',
          '請使用 https://cool.ntu.edu.tw/ 開頭的連結。',
        ),
      )
    const zh = lang === 'zh' && course?.titleZh
    const data: Course = {
      ...course,
      id: course?.id || newId(),
      title: zh ? course.title : name,
      titleZh: zh ? name : course?.titleZh,
      teacher: zh ? course.teacher : value(form, 'teacher'),
      teacherZh: zh ? value(form, 'teacher') : course?.teacherZh,
      notes: zh ? course.notes : value(form, 'notes'),
      notesZh: zh ? value(form, 'notes') : course?.notesZh,
      url: safeLink(url),
      code,
      cover,
      pinned: form.has('pinned'),
    }
    update((b) => ({ ...b, courses: upsert(b.courses, data) }))
    saved()
  }
  const del = () => {
    if (!course) return
    update((b) => deleteCourse(b, course.id))
    if (route.page === 'course') navigate('courses')
    removed()
  }
  const choices = [
    t('Computing', '電腦'),
    t('Math', '數學'),
    t('Economics', '經濟'),
    t('Design', '設計'),
    t('Biology', '生物'),
    t('Literature', '文學'),
  ]
  return (
    <EditorForm
      heading={course ? t('Edit course', '編輯課程') : t('Add course', '新增課程')}
      onSave={save}
      onDelete={!!course && del}
      warning={t(
        'This removes the course and its tasks, events, announcements, and grades from this planner.',
        '將從計畫表刪除這門課及相關待辦事項、行程、公告與成績。',
      )}
      error={error}
    >
      <label className="field">
        {t('Course name', '課程名稱')}
        <input
          required
          autoFocus
          name="title"
          maxLength={160}
          defaultValue={course ? title(course) : ''}
          placeholder={t('e.g. Computer Networks', '例：計算機網路')}
        />
      </label>
      <div className="field-pair">
        <label className="field">
          {t('Course code', '課號')}
          <input name="code" maxLength={50} required defaultValue={course?.code} placeholder="CSIE 3310" />
        </label>
        <label className="field">
          {t('Instructor', '授課教師')}
          <input
            name="teacher"
            maxLength={120}
            defaultValue={course ? teacher(course) : ''}
            placeholder={t('Optional', '選填')}
          />
        </label>
      </div>
      <fieldset className="cover-options">
        <legend>{t('Course cover', '課程封面')}</legend>
        <div>
          {covers.map((item, index) => (
            <button
              key={item}
              type="button"
              onClick={() => setCover(item)}
              aria-label={choices[index]}
              aria-pressed={item === cover}
            >
              <img src={coverArt(item)} alt="" />
              {item === cover && (
                <i>
                  <Check size={13} strokeWidth={3} />
                </i>
              )}
            </button>
          ))}
        </div>
      </fieldset>
      <label className="field">
        {t('Course notes', '課程筆記')}
        <textarea
          name="notes"
          rows={3}
          defaultValue={lang === 'zh' && course?.notesZh ? course.notesZh : course?.notes}
          placeholder={t('Optional', '選填')}
          maxLength={12000}
        />
      </label>
      <label className="field">
        {t('NTU COOL link', 'NTU COOL 連結')}
        <input
          type="url"
          name="url"
          defaultValue={course?.url}
          placeholder="https://cool.ntu.edu.tw/courses/…"
          maxLength={800}
        />
      </label>
      <label className="tick">
        <input type="checkbox" name="pinned" defaultChecked={course?.pinned ?? true} />
        {t('Add to favorites', '加入最愛')}
      </label>
    </EditorForm>
  )
}

export function TaskEditor({ action }: { action: EditAction }) {
  const { board, update, t, title, body, today, lang, route, navigate } = useApp()
  const task = board.tasks.find((it) => it.id === action.id)
  const cool = task?.source === 'cool'
  const original = task?.sourceDue ?? task?.due ?? ''
  const [due, setDue] = useState(!task || !!task.due)
  const [date, setDate] = useState(task?.due ? dayOf(task.due) : action.date || today)
  const [time, setTime] = useState(task?.due ? timeOf(task.due) : '23:59')
  const { error, value, saved, removed, titleError } = useForm()
  const finishTask = () => {
    saved()
    if (route.page === 'calendar' && route.param !== 'todos') {
      if (!due) navigate('assignments')
      else if (date !== (route.param || today)) navigate('calendar', date)
    }
  }
  const save: Save = (e) => {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    const deadline = due ? date + 'T' + time : ''
    if (cool) {
      // Live content is read-only. A refresh may have replaced the rest of this row.
      update((b) => ({
        ...b,
        tasks: b.tasks.map((item) => (item.id === task.id ? planDue(item, deadline) : item)),
      }))
      finishTask()
      return
    }
    const name = value(form, 'title')
    if (!name) return titleError()
    const zh = lang === 'zh' && task?.titleZh
    const next: Task = {
      ...(task ? planDue(task, deadline) : {}),
      id: task?.id || newId(),
      courseId: value(form, 'course'),
      title: zh ? task.title : name,
      titleZh: zh ? name : task?.titleZh,
      due: deadline,
      body: zh ? task.body : value(form, 'body'),
      bodyZh: zh ? value(form, 'body') : task?.bodyZh,
      done: task?.done || false,
    }
    update((b) => ({ ...b, tasks: upsert(b.tasks, next) }))
    finishTask()
  }
  const del = () => {
    update((b) => ({ ...b, tasks: b.tasks.filter((k) => k.id !== task?.id) }))
    removed()
  }
  return (
    <EditorForm
      heading={
        cool
          ? t('Planner deadline', '計畫截止時間')
          : task
            ? t('Edit task', '編輯待辦事項')
            : t('Add task', '新增待辦事項')
      }
      onSave={save}
      onDelete={!cool && !!task && del}
      error={error}
    >
      {cool ? (
        <h3>{title(task)}</h3>
      ) : (
        <>
          <label className="field">
            {t('Task name', '待辦事項名稱')}
            <input
              autoFocus
              required
              name="title"
              maxLength={250}
              defaultValue={task ? title(task) : ''}
              placeholder={t('What do you need to do?', '你需要完成什麼？')}
            />
          </label>
          <ClassSelect current={task?.courseId || action.courseId || ''} />
        </>
      )}
      {task && (
        <div className="notice warning">
          <div>
            <strong>
              {cool ? t('COOL deadline', 'COOL 期限') : t('Original date', '原始日期')} ·{' '}
              {original ? original.replace('T', ' ') : t('No due date', '無截止日期')}
            </strong>
            <div>
              {cool
                ? t(
                    'Only your planner changes. COOL still uses the official deadline.',
                    '變更只會套用於個人計畫，實際繳交仍以 COOL 公告的期限為準。',
                  )
                : t(
                    'Changed dates are marked as personal in your planner.',
                    '變更日期後會在計畫中標示為自訂。',
                  )}
            </div>
            {task.sourceDue !== undefined && (
              <button
                type="button"
                className="link"
                onClick={() => {
                  setDue(!!original)
                  setDate(original ? dayOf(original) : today)
                  setTime(original ? timeOf(original) : '23:59')
                }}
              >
                {t('Restore original date', '還原原始日期')}
              </button>
            )}
          </div>
        </div>
      )}
      <label className="tick">
        <input type="checkbox" checked={due} onChange={(e) => setDue(e.target.checked)} />
        {t('Set a deadline', '設定截止日期')}
      </label>
      <div className="field-pair" hidden={!due}>
        <label className="field">
          {t('Due date', '截止日期')}
          <input
            type="date"
            name="date"
            min="1900-01-01"
            max="2200-12-31"
            required={due}
            disabled={!due}
            value={date}
            onChange={(e) => setDate(e.target.value)}
          />
        </label>
        <label className="field">
          {t('Time (Taipei)', '時間（臺北）')}
          <input
            type="time"
            name="time"
            required={due}
            disabled={!due}
            value={time}
            onChange={(e) => setTime(e.target.value)}
          />
        </label>
      </div>
      {!cool && (
        <label className="field">
          {t('Description', '說明')}
          <textarea
            rows={5}
            name="body"
            maxLength={12000}
            defaultValue={task ? body(task) : ''}
            placeholder={t('Instructions or links (optional)', '說明或連結（選填）')}
          />
        </label>
      )}
    </EditorForm>
  )
}

export function EventEditor({ action }: { action: EditAction }) {
  const { board, courseById, update, t, title, body, today, lang, navigate, route } = useApp()
  const event = board.events.find((it) => it.id === action.id)
  const initial = courseById(action.courseId || '')
  const [name, setName] = useState(event ? title(event) : initial ? title(initial) : '')
  const [repeating, setRepeating] = useState(!!event?.weeklyUntil)
  const [date, setDate] = useState(event ? dayOf(event.start) : action.date || today)
  const [allDay, setAllDay] = useState(!!event?.allDay)
  const { error, value, setError, saved, removed, titleError } = useForm()
  const save: Save = (e) => {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    const text = name.trim()
    if (!text) return titleError()
    const start = allDay ? '00:00' : value(form, 'start')
    const end = allDay ? '23:59' : value(form, 'end')
    if (end <= start)
      return setError(t('The end time must be after the start time.', '結束時間必須晚於開始時間。'))
    const zh = lang === 'zh' && event?.titleZh
    const next: EventItem = {
      ...event,
      id: event?.id || newId(),
      courseId: value(form, 'course'),
      title: zh ? event.title : text,
      titleZh: zh ? text : event?.titleZh,
      start: date + 'T' + start,
      end: date + 'T' + end,
      allDay,
      room: zh ? event.room : value(form, 'room'),
      roomZh: zh ? value(form, 'room') : event?.roomZh,
      body: zh ? event.body : value(form, 'body'),
      bodyZh: zh ? value(form, 'body') : event?.bodyZh,
      weeklyUntil: repeating ? value(form, 'until') : undefined,
    }
    update((b) => ({ ...b, events: upsert(b.events, next) }))
    saved()
    if (route.page === 'assignments' || route.page === 'calendar') navigate('calendar', date)
  }
  const del = () => {
    update((b) => ({ ...b, events: b.events.filter((k) => k.id !== event?.id) }))
    removed()
  }
  const weekly = !!event?.weeklyUntil
  return (
    <EditorForm
      heading={
        event
          ? weekly
            ? t('Edit weekly series', '編輯每週行程')
            : t('Edit event', '編輯行程')
          : t('Add event', '新增行程')
      }
      error={error}
      onSave={save}
      onDelete={!!event && del}
      warning={
        weekly
          ? t('Delete every occurrence of this weekly event?', '刪除此每週行程的所有活動？')
          : undefined
      }
    >
      <label className="field">
        {t('Event name', '行程名稱')}
        <input
          autoFocus
          required
          maxLength={250}
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder={t('Class, meeting or study session', '課程、會議或讀書時間')}
        />
      </label>
      <ClassSelect
        current={event?.courseId || action.courseId || ''}
        onChange={(id) => {
          const c = courseById(id)
          if (c && !name.trim()) setName(title(c))
        }}
      />
      <div className="field-pair">
        <label className="field">
          {repeating ? t('First date', '首次日期') : t('Date', '日期')}
          <input
            type="date"
            value={date}
            onChange={(e) => setDate(e.target.value)}
            required
            min="1900-01-01"
            max="2200-12-31"
          />
        </label>
        <label className="tick">
          <input type="checkbox" checked={allDay} onChange={(e) => setAllDay(e.target.checked)} />
          {t('All day', '全天')}
        </label>
      </div>
      <div className="field-pair" hidden={allDay}>
        <label className="field">
          {t('Start (Taipei)', '開始（臺北）')}
          <input
            type="time"
            name="start"
            required={!allDay}
            disabled={allDay}
            defaultValue={event ? timeOf(event.start) : '09:10'}
          />
        </label>
        <label className="field">
          {t('End (Taipei)', '結束（臺北）')}
          <input
            type="time"
            name="end"
            required={!allDay}
            disabled={allDay}
            defaultValue={event ? timeOf(event.end) : '11:00'}
          />
        </label>
      </div>
      <label className="tick">
        <input type="checkbox" checked={repeating} onChange={(e) => setRepeating(e.target.checked)} />
        {t('Repeat weekly', '每週重複')}
      </label>
      {repeating && (
        <label className="field">
          {t('Repeat until', '重複至')}
          <input
            name="until"
            type="date"
            required
            min={date}
            max="2200-12-31"
            defaultValue={event?.weeklyUntil || (date ? moveDay(date, 112) : today)}
          />
        </label>
      )}
      <label className="field">
        {t('Location', '地點')}
        <input
          name="room"
          maxLength={200}
          defaultValue={lang === 'zh' && event?.roomZh ? event.roomZh : event?.room}
          placeholder={t('Room or meeting place (optional)', '教室或會議地點（選填）')}
        />
      </label>
      <label className="field">
        {t('Notes', '備註')}
        <textarea
          name="body"
          maxLength={12000}
          rows={2}
          defaultValue={event ? body(event) : ''}
          placeholder={t('Optional', '選填')}
        />
      </label>
    </EditorForm>
  )
}

export function GradeEditor({ action }: { action: EditAction }) {
  const { board, update, t, title, today, lang } = useApp()
  const grade = board.grades.find((it) => it.id === action.id)
  const { error, value, saved, removed, titleError } = useForm()
  const save: Save = (e) => {
    e.preventDefault()
    const form = new FormData(e.currentTarget)
    const name = value(form, 'title')
    if (!name) return titleError()
    const zh = lang === 'zh' && grade?.titleZh
    const next: Grade = {
      ...grade,
      id: grade?.id || newId(),
      title: zh ? grade.title : name,
      titleZh: zh ? name : grade?.titleZh,
      courseId: value(form, 'course'),
      score: Number(value(form, 'score')),
      total: Number(value(form, 'total')),
      date: value(form, 'date'),
    }
    update((b) => ({ ...b, grades: upsert(b.grades, next) }))
    saved()
  }
  const del = () => {
    update((b) => ({ ...b, grades: b.grades.filter((k) => k.id !== grade?.id) }))
    removed()
  }
  return (
    <EditorForm
      heading={grade ? t('Edit grade', '編輯成績') : t('Add grade', '新增成績')}
      error={error}
      onSave={save}
      onDelete={!!grade && del}
    >
      <label className="field">
        {t('Assignment or exam', '作業或考試名稱')}
        <input required autoFocus name="title" maxLength={250} defaultValue={grade ? title(grade) : ''} />
      </label>
      <ClassSelect required current={grade?.courseId || action.courseId || board.courses[0]?.id} />
      <div className="field-pair">
        <label className="field">
          {t('Points earned', '得分')}
          <input
            type="number"
            name="score"
            inputMode="decimal"
            min="0"
            max="1000000"
            step=".01"
            required
            defaultValue={grade?.score}
          />
        </label>
        <label className="field">
          {t('Points possible', '滿分')}
          <input
            type="number"
            name="total"
            inputMode="decimal"
            min=".01"
            max="1000000"
            step=".01"
            required
            defaultValue={grade?.total || 100}
          />
        </label>
      </div>
      <label className="field">
        {t('Date graded', '評分日期')}
        <input
          type="date"
          name="date"
          min="1900-01-01"
          max="2200-12-31"
          required
          defaultValue={grade?.date || today}
        />
      </label>
    </EditorForm>
  )
}
