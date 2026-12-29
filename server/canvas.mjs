export const university = 'https://cool.ntu.edu.tw'
export const scopes = [
  'url:GET|/api/v1/users/:user_id/profile',
  'url:GET|/api/v1/courses',
  'url:GET|/api/v1/courses/:course_id/assignments',
  'url:GET|/api/v1/announcements',
  'url:GET|/api/v1/calendar_events',
]

const wallTime = new Intl.DateTimeFormat('sv-SE', {
  timeZone: 'Asia/Taipei',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
})
function local(value) {
  if (!value) return ''
  if (/^\d{4}-\d\d-\d\d$/.test(value)) return value + 'T00:00'
  const time = new Date(value)
  return Number.isFinite(time.getTime()) ? wallTime.format(time).replace(' ', 'T') : ''
}
function clean(text, max = 350) {
  return String(text ?? '')
    .trim()
    .slice(0, max)
}
// API rich text is displayed only as plain text. The official link retains all formatting and attachments.
function plain(html) {
  const named = {
    amp: '&',
    lt: '<',
    gt: '>',
    quot: '"',
    apos: "'",
    nbsp: ' ',
    ndash: '–',
    mdash: '—',
    rsquo: '’',
    ldquo: '“',
    rdquo: '”',
  }
  return clean(html, 80000)
    .replace(/<\s*(br\b[^>]*|\/p|\/div|\/li|\/h[1-6])>/gi, '\n')
    .replace(/<[^>]*>/g, '')
    .replace(/&(#x[0-9a-f]+|#\d+|[a-z]+);/gi, (raw, entity) => {
      if (entity[0] === '#') {
        const code =
          entity[1].toLowerCase() === 'x' ? Number.parseInt(entity.slice(2), 16) : Number(entity.slice(1))
        return code > 0 && code <= 0x10ffff ? String.fromCodePoint(code) : ''
      }
      return Object.hasOwn(named, entity) ? named[entity] : raw
    })
    .replace(/\n{3,}/g, '\n\n')
    .trim()
    .slice(0, 12000)
}

function requireId(value) {
  const id = String(value)
  if (!/^\d{1,24}$/.test(id)) throw new Error('Invalid Canvas ID')
  return id
}
function courseId(id) {
  return 'cool-c-' + requireId(id)
}
const themes = ['code', 'math', 'economics', 'design', 'biology', 'literature']
function theme(code, index) {
  const hints = [
    /CSIE|EE\s?\d|資訊|程式|Computer|Data Structure/i,
    /MATH|數學|代數|Calculus/i,
    /ECON|ACCT|經濟|Finance/i,
    /Design|設計|藝術/i,
    /BIO|LS\s?\d|生物|生命|化學/i,
    /FL\s?\d|ENGL|English|文學|語文|英文/i,
  ]
  return themes[hints.findIndex((rx) => rx.test(code))] || themes[index % themes.length]
}

export class CanvasError extends Error {
  constructor(status) {
    super('Unable to read NTU COOL data')
    this.status = status
  }
}
export async function readBoard(token, fetchImpl = fetch, now = Date.now()) {
  const deadline = AbortSignal.timeout(36500)
  let partial = false
  const day = (n) => new Date(now + n * 86400000).toISOString()
  async function request(url) {
    const response = await fetchImpl(url.toString(), {
      method: 'GET',
      redirect: 'error',
      cache: 'no-store',
      headers: {
        Accept: 'application/json+canvas-string-ids, application/json',
        Authorization: 'Bearer ' + token,
      },
      signal: AbortSignal.any([deadline, AbortSignal.timeout(13000)]),
    })
    if (!response.ok) throw new CanvasError(response.status)
    return response
  }
  async function list(path, params = {}) {
    const url = new URL('/api/v1/' + path, university)
    url.searchParams.set('per_page', '100')
    for (const [key, values] of Object.entries(params)) {
      for (const v of [values].flat()) url.searchParams.append(key, v)
    }
    const results = []
    for (let page = 1; page <= 10; page++) {
      url.searchParams.set('page', String(page))
      const response = await request(url)
      const entries = await response.json()
      if (!Array.isArray(entries)) throw new CanvasError(502)
      results.push(...entries)
      const hasMore = /\brel\s*=\s*"?next\b/i.test(response.headers.get('link') || '')
      if (!hasMore) break
      // Never forward the bearer token to a Link header URL.
      if (page === 10) partial = true
    }
    return results
  }
  const [profile, raw] = await Promise.all([
    request(university + '/api/v1/users/self/profile').then((r) => r.json()),
    list('courses', {
      enrollment_type: 'student',
      enrollment_state: 'active',
      'include[]': ['teachers', 'term'],
      'state[]': 'available',
    }),
  ])
  const user = {
    id: requireId(profile.id),
    name: clean(profile.short_name || profile.name || 'Student', 120),
  }
  const active = raw.filter((c) => c.id && c.name && !c.access_restricted_by_date)
  if (active.length > 40) partial = true
  const courses = active.slice(0, 40).map((course, index) => {
    const id = requireId(course.id)
    const code = clean(course.course_code || course.id, 80)
    const title = clean(course.name)
    return {
      id: courseId(id),
      source: 'cool',
      code,
      title,
      teacher: clean(
        (course.teachers || [])
          .map((t) => t.display_name || t.short_name || t.name)
          .filter(Boolean)
          .join(', '),
      ),
      cover: theme(code + ' ' + title, index),
      pinned: index < 3,
      url: university + '/courses/' + id,
    }
  })
  const data = { courses, tasks: [], grades: [], events: [], announcements: [] }
  const ids = courses.map((c) => c.id.slice(7))
  const allowed = new Set(ids)
  const jobs = []
  const seenPosts = new Set(),
    seenEvents = new Set()
  for (const id of ids)
    jobs.push(async () => {
      const assignments = await list('courses/' + id + '/assignments', { 'include[]': 'submission' })
      for (const a of assignments) {
        if (!a.id || !a.name || a.published === false) continue
        const assignmentId = requireId(a.id)
        const submission = a.submission || {}
        const submitted = Boolean(
          !submission.missing &&
          (submission.submitted_at ||
            submission.excused ||
            ['submitted', 'graded', 'pending_review'].includes(submission.workflow_state)),
        )
        const task = {
          id: 'cool-a-' + assignmentId,
          source: 'cool',
          courseId: courseId(id),
          title: clean(a.name),
          points: typeof a.points_possible === 'number' ? a.points_possible : undefined,
          body: plain(a.description),
          due: local(a.due_at),
          submitted,
          done: submitted,
          url: university + '/courses/' + id + '/assignments/' + assignmentId,
        }
        data.tasks.push(task)
        if (typeof submission.score === 'number' && task.points > 0 && !submission.excused) {
          data.grades.push({
            id: 'cool-g-' + assignmentId,
            source: 'cool',
            title: task.title,
            courseId: task.courseId,
            score: submission.score,
            total: task.points,
            date: local(submission.graded_at || submission.submitted_at || a.due_at).slice(0, 10),
            url: task.url,
          })
        }
      }
    })
  for (let offset = 0; offset < ids.length; offset += 10) {
    const contexts = ids.slice(offset, offset + 10).map((id) => 'course_' + id)
    jobs.push(async () => {
      const posts = await list('announcements', {
        'context_codes[]': contexts,
        start_date: day(-120),
        end_date: day(0),
        active_only: 'true',
      })
      for (const a of posts) {
        const id = String(a.context_code || '').match(/^course_(\d+)$/)?.[1] || String(a.course_id || '')
        const posted = local(a.posted_at || a.created_at)
        if (!allowed.has(id) || !a.id || !posted || seenPosts.has(String(a.id))) continue
        seenPosts.add(String(a.id))
        data.announcements.push({
          id: 'cool-p-' + requireId(a.id),
          source: 'cool',
          courseId: courseId(id),
          title: clean(a.title || 'NTU COOL'),
          body: plain(a.message),
          posted,
          read: a.read_state === 'read',
          saved: false,
          url: university + '/courses/' + id + '/discussion_topics/' + a.id,
        })
      }
    })
    jobs.push(async () => {
      const events = await list('calendar_events', {
        'context_codes[]': contexts,
        type: 'event',
        start_date: day(-30),
        end_date: day(120),
      })
      for (const e of events) {
        const id = String(e.effective_context_code || e.context_code || '').match(/^course_(\d+)$/)?.[1]
        const start = local(e.all_day && e.all_day_date ? e.all_day_date : e.start_at)
        if (!start || !e.id || !allowed.has(id) || seenEvents.has(String(e.id))) continue
        seenEvents.add(String(e.id))
        data.events.push({
          id: 'cool-e-' + requireId(e.id),
          source: 'cool',
          courseId: courseId(id),
          title: clean(e.title || 'NTU COOL'),
          body: plain(e.description),
          room: clean(e.location_name || e.location_address),
          allDay: !!e.all_day,
          start,
          end: local(e.end_at) || start,
          url: university + '/calendar?event_id=' + e.id,
        })
      }
    })
  }
  async function worker() {
    while (jobs.length) {
      const job = jobs.shift()
      try {
        await job()
      } catch (error) {
        if (error instanceof CanvasError && error.status === 401) throw error
        partial = true
        if (deadline.aborted || error?.status === 429) {
          jobs.length = 0
          break
        }
      }
    }
  }
  await Promise.all(Array.from({ length: Math.min(3, jobs.length) }, worker))
  data.announcements.sort((a, b) => b.posted.localeCompare(a.posted))
  return { data, user, partial }
}
