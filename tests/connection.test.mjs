import assert from 'node:assert/strict'
import { test } from 'node:test'
import { createCoolApi } from '../server/cool.mjs'
import { university } from '../server/canvas.mjs'

const env = {
  COOL_CLIENT_ID: 'example-client',
  COOL_CLIENT_SECRET: 'example-secret',
  APP_ORIGIN: 'https://planner.example.test',
}
const user = { id: '44', name: 'Example Student' }
function simulator({ denied = '', expiry = 1800 } = {}) {
  const calls = []
  const fetchImpl = async (url, options) => {
    const target = new URL(url)
    const { pathname, searchParams } = target
    assert.equal(target.origin, university)
    assert.equal(options.redirect, 'error')
    calls.push([pathname, options.method])
    if (pathname === '/login/oauth2/token') {
      if (options.method === 'DELETE') return Response.json({})
      assert.equal(options.method, 'POST')
      assert.equal(options.body.get('client_secret'), env.COOL_CLIENT_SECRET)
      assert.equal(options.body.get('code'), 'legit-example-code')
      return Response.json({ access_token: 'test-access-token', expires_in: expiry })
    }
    assert.equal(options.headers.Authorization, 'Bearer test-access-token')
    assert.equal(options.method, 'GET')
    if (denied && pathname.endsWith(denied))
      return Response.json({ error: 'Insufficient rights' }, { status: 403 })
    if (pathname === '/api/v1/users/self/profile') return Response.json(user)
    if (pathname === '/api/v1/courses') {
      assert.equal(searchParams.get('enrollment_state'), 'active')
      if (searchParams.get('page') === '1') {
        return Response.json(
          [
            {
              id: '70',
              name: 'Data Structures',
              course_code: 'CSIE 1212',
              teachers: [{ display_name: 'Prof. Student' }],
            },
          ],
          { headers: { Link: '<https://elsewhere.example.test/?page=2>; rel="next"' } },
        )
      }
      return Response.json([{ id: '72', name: 'Linear Algebra', course_code: 'MATH 1211' }])
    }
    if (pathname === '/api/v1/courses/70/assignments')
      return Response.json([
        {
          id: '105',
          name: 'First lab',
          description: '<p>Overview &amp; steps</p><p>Review.</p>',
          points_possible: 12,
          due_at: '2026-12-31T17:00:00Z',
          submission: { workflow_state: 'graded', submitted_at: '2026-12-15T12:36:00Z', score: 0 },
        },
        {
          id: '106',
          name: 'Second lab',
          submission: { workflow_state: 'unsubmitted' },
          points_possible: 20,
        },
      ])
    if (pathname === '/api/v1/courses/72/assignments') return Response.json([])
    if (pathname === '/api/v1/announcements')
      return Response.json([
        {
          id: '285',
          context_code: 'course_72',
          title: 'Guide',
          message: '<p>Read this.</p>',
          posted_at: '2026-12-10T12:23:00Z',
        },
        { id: '286', context_code: 'course_51', title: 'Outside', posted_at: '2026-12-10T12:23:00Z' },
      ])
    if (pathname === '/api/v1/calendar_events')
      return Response.json([
        {
          id: '465',
          title: 'Lecture',
          context_code: 'course_70',
          start_at: '2026-12-30T01:10:00Z',
          end_at: '2026-12-30T03:00:00Z',
        },
      ])
    throw new Error('Unexpected request')
  }
  let time = Date.parse('2026-12-29T13:00:00Z')
  const api = createCoolApi({ env, fetchImpl, clock: () => time })
  return {
    api,
    calls,
    advance: (ms) => {
      time += ms
    },
  }
}

async function request(api, url, cookie = '', method = 'GET', extra = {}) {
  const headers = {}
  const response = {
    setHeader(k, v) {
      headers[k.toLowerCase()] = v
    },
    writeHead(status, h = {}) {
      this.status = status
      for (const [k, v] of Object.entries(h)) this.setHeader(k, v)
    },
    end(payload) {
      this.data = payload ? JSON.parse(payload) : null
    },
  }
  await api({ url, method, headers: { cookie, ...extra } }, response)
  return { headers, status: response.status, data: response.data }
}
async function start(api) {
  const res = await request(api, '/api/connect')
  const auth = new URL(res.headers.location)
  return {
    cookie: res.headers['set-cookie'].split(';')[0],
    state: auth.searchParams.get('state'),
    url: auth,
  }
}
async function login(api) {
  const { cookie, state } = await start(api)
  const res = await request(api, '/api/callback?state=' + state + '&code=legit-example-code', cookie)
  assert.equal(res.status, 303)
  assert.equal(res.headers.location, '/?auth=success#/dashboard')
  assert.match(res.headers['set-cookie'][1], /HttpOnly; Path=\/; SameSite=Lax;.*Secure/)
  return res.headers['set-cookie'][1].split(';')[0]
}

test('default build runs without secrets and disables OAuth when unconfigured', async () => {
  const api = createCoolApi({ env: {} })
  const status = await request(api, '/api/status')
  assert.deepEqual(status.data, { configured: false, signedIn: false })
  assert.match(status.headers['cache-control'], /no-store/)
  assert.equal((await request(api, '/api/connect')).status, 503)
  assert.throws(() => createCoolApi({ env: { ...env, APP_ORIGIN: 'http://planner.example.test' } }))
})

test('a one-use state and the browser cookie are both required', async () => {
  const { api, calls } = simulator()
  const { cookie, state, url } = await start(api)
  assert.equal(url.href.startsWith(university + '/login/oauth2/auth?'), true)
  assert.equal(url.searchParams.get('redirect_uri'), env.APP_ORIGIN + '/api/callback')
  assert.equal(
    url.searchParams
      .get('scope')
      .split(' ')
      .every((s) => s.startsWith('url:GET|')),
    true,
  )
  assert.equal(url.searchParams.has('client_secret'), false)
  const path = '/api/callback?state=' + state + '&code=legit-example-code'
  assert.equal((await request(api, path)).headers.location, '/?auth=failed#/settings')
  assert.match((await request(api, path, cookie)).headers.location, /success/)
  assert.match((await request(api, path, cookie)).headers.location, /failed/)
  assert.equal(calls.length, 1)
  const next = await start(api)
  assert.match(
    (await request(api, '/api/callback?state=wrong&code=a', next.cookie)).headers.location,
    /failed/,
  )
  assert.equal(calls.length, 1)
})

test('connected sync returns only normalized data, including zero scores and paginated courses', async () => {
  const { api, calls } = simulator()
  const cookie = await login(api)
  assert.ok(!cookie.includes('test-access-token'))
  const response = await request(api, '/api/sync', cookie)
  assert.equal(response.status, 200)
  assert.equal(response.data.partial, false)
  assert.deepEqual(response.data.user, user)
  assert.equal(JSON.stringify(response).includes('test-access-token'), false)
  const { courses, grades, events, tasks, announcements } = response.data.data
  assert.equal(courses.length, 2)
  assert.equal(courses[0].teacher, 'Prof. Student')
  assert.equal(grades[0].score, 0)
  assert.equal(grades[0].courseId, courses[0].id)
  assert.equal(tasks.length, 2)
  assert.equal(tasks[0].body, 'Overview & steps\nReview.')
  assert.equal(tasks[0].due, '2027-01-01T01:00')
  assert.equal(tasks[0].submitted, true)
  assert.equal(tasks[1].done, false)
  assert.equal(announcements.length, 1)
  assert.equal(announcements[0].courseId, courses[1].id)
  assert.equal(events[0].start, '2026-12-30T09:10')
  assert.ok(calls.filter(([path]) => path.startsWith('/api/')).every(([, method]) => method === 'GET'))
})
test('unavailable optional data sets a partial status while retaining courses', async () => {
  const { api } = simulator({ denied: '/announcements' })
  const cookie = await login(api)
  const res = await request(api, '/api/sync', cookie)
  assert.ok(res.data.partial)
  assert.equal(res.data.data.courses.length, 2)
  assert.equal(res.data.data.announcements.length, 0)
})
test('sign-out invalidates the current browser session and requests revocation', async () => {
  const { api, calls } = simulator()
  const cookie = await login(api)
  assert.equal((await request(api, '/api/status', cookie)).data.signedIn, true)
  assert.equal((await request(api, '/api/signout', cookie, 'POST')).status, 403)
  assert.equal(
    (
      await request(api, '/api/signout', cookie, 'POST', {
        'x-cool': 'signout',
        origin: 'https://another.example.test',
      })
    ).status,
    403,
  )
  assert.equal((await request(api, '/api/signout', cookie, 'POST', { 'x-cool': 'signout' })).status, 200)
  assert.equal(calls.at(-1)[1], 'DELETE')
  assert.equal((await request(api, '/api/sync', cookie)).status, 401)
  assert.equal((await request(api, '/api/status', cookie)).data.signedIn, false)
})
test('expired logins and sessions do not outlive their timeout', async () => {
  const { api, advance } = simulator({ expiry: 3 })
  const first = await start(api)
  advance(601000)
  assert.match(
    (await request(api, '/api/callback?state=' + first.state + '&code=legit-example-code', first.cookie))
      .headers.location,
    /failed/,
  )
  const cookie = await login(api)
  advance(3100)
  assert.equal((await request(api, '/api/sync', cookie)).status, 401)
})
