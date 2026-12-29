import { randomBytes } from 'node:crypto'
import { university, scopes, readBoard } from './canvas.mjs'

const random = () => randomBytes(32).toString('base64url')
function getConfig(env) {
  const id = env.COOL_CLIENT_ID
  const secret = env.COOL_CLIENT_SECRET
  if (!id || !secret || !env.APP_ORIGIN) return null
  const url = new URL(env.APP_ORIGIN)
  if (
    !['https:', 'http:'].includes(url.protocol) ||
    (url.protocol !== 'https:' && !['localhost', '127.0.0.1'].includes(url.hostname)) ||
    url.username ||
    url.password ||
    url.pathname !== '/' ||
    url.search ||
    url.hash
  ) {
    throw new Error('APP_ORIGIN must be an HTTPS origin or a localhost development URL')
  }
  return {
    id,
    secret,
    origin: url.origin,
    callback: url.origin + '/api/callback',
    secure: url.protocol === 'https:',
    scope: env.COOL_SCOPES ?? scopes.join(' '),
  }
}
function sessionCookie(req, name) {
  const prefix = name + '='
  return (req.headers.cookie || '')
    .split(';')
    .map((s) => s.trim())
    .find((s) => s.startsWith(prefix))
    ?.slice(prefix.length)
}
function reply(res, status, value) {
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' })
  res.end(JSON.stringify(value))
}
function redirect(res, path) {
  res.writeHead(303, { Location: path })
  res.end()
}

export function createCoolApi({ env = process.env, fetchImpl = fetch, clock = Date.now } = {}) {
  const config = getConfig(env)
  const states = new Map()
  const sessions = new Map()
  const prefix = config?.secure ? '__Host-cool-' : 'cool-'
  const cookie = (key, value, seconds) =>
    prefix +
    key +
    '=' +
    value +
    '; HttpOnly; Path=/; SameSite=Lax; Max-Age=' +
    seconds +
    (config?.secure ? '; Secure' : '')
  const tokenEndpoint = university + '/login/oauth2/token'
  return async function api(req, res) {
    res.setHeader('Cache-Control', 'private, no-store')
    res.setHeader('Referrer-Policy', 'no-referrer')
    res.setHeader('X-Content-Type-Options', 'nosniff')
    const url = new URL(req.url, 'http://localhost')
    const path = url.pathname
    for (const map of [states, sessions]) {
      for (const [key, value] of map) if (value.until <= clock()) map.delete(key)
    }
    const sessionId = sessionCookie(req, prefix + 'session')
    const session = sessions.get(sessionId)
    if (path === '/api/status' && req.method === 'GET')
      return reply(res, 200, { configured: !!config, signedIn: !!session })
    if (!config) return reply(res, 503, { error: 'Connection is not configured' })
    if (req.headers.origin && req.headers.origin !== config.origin)
      return reply(res, 403, { error: 'Origin mismatch' })
    if (path === '/api/connect' && req.method === 'GET') {
      if (states.size >= 500) return reply(res, 429, { error: 'Too many sign-in attempts' })
      const state = random()
      const browser = random()
      states.set(browser, { state, until: clock() + 600000 })
      res.setHeader('Set-Cookie', cookie('login', browser, 600))
      const auth = new URL(university + '/login/oauth2/auth')
      auth.searchParams.set('client_id', config.id)
      auth.searchParams.set('redirect_uri', config.callback)
      auth.searchParams.set('response_type', 'code')
      auth.searchParams.set('state', state)
      if (config.scope) auth.searchParams.set('scope', config.scope)
      return redirect(res, auth.href)
    }
    if (path === '/api/callback' && req.method === 'GET') {
      const browser = sessionCookie(req, prefix + 'login')
      const check = states.get(browser)
      states.delete(browser)
      const code = url.searchParams.get('code')
      const clear = cookie('login', '', 0)
      res.setHeader('Set-Cookie', clear)
      if (!code || !check || check.state !== url.searchParams.get('state') || url.searchParams.has('error'))
        return redirect(res, '/?auth=failed#/settings')
      try {
        const response = await fetchImpl(tokenEndpoint, {
          method: 'POST',
          redirect: 'error',
          cache: 'no-store',
          signal: AbortSignal.timeout(13000),
          headers: { Accept: 'application/json', 'Content-Type': 'application/x-www-form-urlencoded' },
          body: new URLSearchParams({
            grant_type: 'authorization_code',
            client_id: config.id,
            client_secret: config.secret,
            redirect_uri: config.callback,
            code,
          }),
        })
        if (!response.ok) throw new Error('Authorization denied')
        const body = await response.json()
        if (typeof body.access_token !== 'string' || !body.access_token)
          throw new Error('Invalid authorization response')
        const seconds = Math.min(3600, Math.max(1, Math.floor(Number(body.expires_in) || 3600)))
        const id = random()
        sessions.delete(sessionId)
        sessions.set(id, { token: body.access_token, until: clock() + seconds * 1000 })
        res.setHeader('Set-Cookie', [clear, cookie('session', id, seconds)])
        return redirect(res, '/?auth=success#/dashboard')
      } catch {
        return redirect(res, '/?auth=failed#/settings')
      }
    }
    if (path === '/api/signout' && req.method === 'POST') {
      if (req.headers['x-cool'] !== 'signout') return reply(res, 403, { error: 'Invalid request' })
      sessions.delete(sessionId)
      res.setHeader('Set-Cookie', cookie('session', '', 0))
      if (session) {
        // This revokes only the current app's grant. The university's web session is unchanged.
        try {
          await fetchImpl(tokenEndpoint, {
            method: 'DELETE',
            redirect: 'error',
            headers: { Authorization: 'Bearer ' + session.token },
            signal: AbortSignal.timeout(5000),
          })
        } catch {
          /* The app session is already invalidated. */
        }
      }
      return reply(res, 200, { ok: true })
    }
    if (path === '/api/sync' && req.method === 'GET') {
      if (!session) return reply(res, 401, { error: 'Sign in to sync' })
      try {
        // Coalesce concurrent syncs for this session.
        session.request ??= readBoard(session.token, fetchImpl, clock()).finally(() => {
          delete session.request
        })
        const board = await session.request
        if (!sessions.has(sessionId) || session.until <= clock())
          return reply(res, 401, { error: 'Session expired' })
        return reply(res, 200, board)
      } catch (error) {
        if (error?.status === 401) {
          sessions.delete(sessionId)
          res.setHeader('Set-Cookie', cookie('session', '', 0))
          return reply(res, 401, { error: 'Please sign in again' })
        }
        return reply(res, 502, { error: 'Could not read course data' })
      }
    }
    return reply(res, 404, { error: 'Unknown resource' })
  }
}
