// Synthetic student Webmail DOM only. Fixture pages are served from memory,
// all requests are intercepted, and no form submission can leave the page.
import { chromium } from '@playwright/test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'

const adapter = readFileSync(new URL('../webmail-login.js', import.meta.url), 'utf8')
  .trim()
  .replace(/;$/, '')
const nonce = '0123456789abcdef0123456789abcdef'
const origin = 'https://wmail1.cc.ntu.edu.tw'
const path = '/rc/index.php'
const url = origin + path
const form = [
  '<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width">',
  '<body class="task-login action-none">',
  '<form id="login-form" name="login-form" method="post" action="/rc/?_task=login">',
  '<input type="hidden" name="_token" value="fixture-only">',
  '<input type="hidden" name="_task" value="login">',
  '<input type="hidden" name="_action" value="login">',
  '<input type="hidden" name="_timezone" id="rcmlogintz" value="Asia/Taipei">',
  '<input type="hidden" name="_url" id="rcmloginurl" value="">',
  '<input name="_user" id="rcmloginuser" class="form-control" required type="text">',
  '<input name="_pass" id="rcmloginpwd" class="form-control" required type="password">',
  '<button type="submit" id="rcmloginsubmit" class="button mainaction submit">Login</button>',
  '</form><div id="messagestack"></div>',
].join('')
const cases = [
  ['Student Webmail', { ok: true }],
  ['Chinese and replay', { ok: true, replay: true, html: form.replace('Login', '登入') }],
  ['No official app', { noApp: true }],
  ['Wrong task', { otherTask: true }],
  ['Nested', { nested: true }],
  ['Other origin', { address: 'https://example.invalid' + path }],
  ['Lookalike', { address: origin + '.invalid' + path }],
  ['Another port', { address: origin + ':8443' + path }],
  ['Insecure', { address: url.replace('https:', 'http:') }],
  ['Other NTU service', { address: 'https://web2.cc.ntu.edu.tw' + path }],
  ['Staff Webmail', { address: origin + '/imp/login.php' }],
  ['Login response', { address: origin + '/rc/?_task=login' }],
  ['Query', { address: url + '?next=fixture' }],
  ['Wrong nonce', { wrongNonce: true }],
  ['Malformed nonce', { invalidNonce: true }],
  ['Wrong page state', { html: form.replace('task-login', 'task-mail') }],
  ['Unexpected form name', { html: form.replace('name="login-form"', 'name="other"') }],
  ['Wrong form ID', { html: form.replace('id="login-form"', 'id="other"') }],
  ['Two forms', { html: form + '<form></form>' }],
  ['GET', { html: form.replace('method="post"', 'method="get"') }],
  ['Cross-origin post', { html: form.replace('action="/rc/', 'action="https://example.invalid/rc/') }],
  ['Other path', { html: form.replace('action="/rc/', 'action="/other/') }],
  ['Different task', { html: form.replace('?_task=login', '?_task=mail') }],
  ['Additional parameters', { html: form.replace('?_task=login', '?_task=login&amp;next=foo') }],
  ['No token', { html: form.replace('name="_token"', 'name="state"') }],
  ['Missing token value', { html: form.replace('value="fixture-only"', 'value=""') }],
  ['Other hidden task', { html: form.replace('name="_task" value="login"', 'name="_task" value="mail"') }],
  [
    'Other hidden action',
    { html: form.replace('name="_action" value="login"', 'name="_action" value="other"') },
  ],
  ['Return URL', { html: form.replace('id="rcmloginurl" value=""', 'id="rcmloginurl" value="/other/"') }],
  ['Identity of timezone', { html: form.replace('rcmlogintz', 'other') }],
  ['Disabled state', { html: form.replace('name="_task"', 'name="_task" disabled') }],
  ['Base override', { html: form + '<base href="/other/">' }],
  ['New window', { html: form.replace('<form ', '<form target="_blank" ') }],
  ['Other encoding', { html: form.replace('<form ', '<form enctype="multipart/form-data" ') }],
  ['Submit override', { html: form.replace('<button ', '<button formaction="/other/" ') }],
  ['Button target', { html: form.replace('<button ', '<button formtarget="_blank" ') }],
  ['No validation', { html: form.replace('<button ', '<button formnovalidate ') }],
  ['Other submit', { html: form.replace('rcmloginsubmit', 'other') }],
  ['Wrong account ID', { html: form.replace('rcmloginuser', 'other') }],
  ['Changed password name', { html: form.replace('name="_pass"', 'name="code"') }],
  ['Changed input', { html: form.replace('type="password"', 'type="text"') }],
  ['Limits changed', { html: form.replace('name="_pass"', 'name="_pass" maxlength="18"') }],
  ['Existing username', { html: form.replace('name="_user"', 'name="_user" value="already"') }],
  ['Existing password', { html: form.replace('name="_pass"', 'name="_pass" value="synthetic"') }],
  ['Invisible password', { html: form.replace('name="_pass"', 'name="_pass" hidden') }],
  ['Disabled button', { html: form.replace('<button ', '<button disabled ') }],
  ['Read-only', { html: form.replace('name="_user"', 'name="_user" readonly') }],
  ['Added hidden field', { html: form.replace('</form>', '<input type="hidden"></form>') }],
  ['Additional verification', { html: form.replace('</form>', '<input name="code"></form>') }],
  ['OTP', { html: form + '<input autocomplete="one-time-code">' }],
  ['CAPTCHA', { html: form + '<div id="captcha"></div>' }],
  ['Error message', { html: form.replace('id="messagestack">', 'id="messagestack">Please retry') }],
  ['Unexpected frame', { html: form + '<iframe srcdoc="Challenge"></iframe>' }],
  ['Challenge', { html: form + '<div class="challenge"></div>' }],
  ...[
    'target',
    'password',
    'state',
    'redirect',
    'app',
    'route',
    'challenge',
    'prefill',
    'edit',
    'key',
    'pointer',
    'hidden',
    'hide',
  ].map((mutate) => ['Changed after ready: ' + mutate, { mutate }]),
  ...['badId', 'longId', 'longPassword', 'newline', 'nul', 'empty', 'malformed', 'object'].map(
    (payload) => ['Bad payload: ' + payload, { payload }],
  ),
]

// All field observations stay in this offline fixture. Only counters and
// booleans leave the page, and native submission is always prevented.
function observe(options) {
  const f = document.forms[0]
  const [user, pass, button] = [...f.elements].filter((e) => e.type !== 'hidden')
  const hidden = [...f.elements].filter((e) => e.type === 'hidden')
  const state = hidden.map((e) => e.value)
  const name = 'u00000000'
  const secret = "fixture'&<>\\中文🎓"
  const startName = user.value
  let startPass = pass.value
  let ready = 0,
    verified = 0,
    submitted = 0,
    exact = false
  if (!options.noApp) window.rcmail = { env: { task: options.otherTask ? 'mail' : 'login' } }
  button.addEventListener('click', () => {
    verified++
  })
  document.addEventListener(
    'submit',
    (e) => {
      e.preventDefault()
      submitted++
      exact =
        hidden.every((el, i) => el.value === state[i]) &&
        e.target === f &&
        e.submitter === button &&
        user.value === name &&
        pass.value === secret
    },
    true,
  )
  window.transfer = async ({ token, mutate, replay, payload }) => {
    const pairs = []
    const send = () => {
      const { port1, port2 } = new MessageChannel()
      pairs.push(port2)
      port2.onmessage = (e) => {
        if (e.data !== 'ready') return
        ready++
        if (mutate === 'target') f.action = 'https://example.invalid/'
        if (mutate === 'password') pass.replaceWith(pass.cloneNode())
        if (mutate === 'state') hidden[0].value = 'another-fixture'
        if (mutate === 'redirect') hidden[4].value = '/redirect'
        if (mutate === 'app') window.rcmail = { env: { task: 'login' } }
        if (mutate === 'route') history.replaceState({}, '', '#another-step')
        if (mutate === 'challenge') f.append(document.createElement('input'))
        if (mutate === 'prefill') startPass = pass.value = 'already typed'
        if (mutate === 'edit') {
          user.value = 't'
          user.dispatchEvent(new Event('input', { bubbles: true }))
          user.value = ''
        }
        if (mutate === 'key') user.dispatchEvent(new KeyboardEvent('keydown', { bubbles: true }))
        if (mutate === 'pointer') user.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true }))
        if (mutate === 'hidden') document.dispatchEvent(new Event('visibilitychange'))
        if (mutate === 'hide') window.dispatchEvent(new Event('pagehide'))
        const data = {
          badId: ['invalid@fixture', secret],
          longId: ['u'.repeat(25), secret],
          longPassword: [name, 'x'.repeat(25)],
          newline: [name, 'foo\nbar'],
          nul: [name, 'foo\0bar'],
          empty: [name, ''],
          object: {},
        }
        const body = payload === 'malformed' ? ']' : JSON.stringify(data[payload] ?? [name, secret])
        port2.postMessage(body)
        if (replay) port2.postMessage(body)
      }
      window.postMessage(token, location.origin, [port1])
    }
    send()
    if (replay) send()
    await new Promise((resolve) => setTimeout(resolve, 110))
    for (const p of pairs) p.close()
    return {
      ready,
      verified,
      submitted,
      exact,
      unchanged: user.value === startName && pass.value === startPass,
    }
  }
}

const browser = await chromium.launch({
  executablePath:
    process.env.CHROMIUM_PATH || (existsSync('/usr/bin/chromium') ? '/usr/bin/chromium' : undefined),
  args: ['--host-resolver-rules=MAP * ~NOTFOUND', '--disable-background-networking'],
})
try {
  const context = await browser.newContext({
    offline: true,
    serviceWorkers: 'block',
    viewport: { width: 384, height: 750 },
    isMobile: true,
    hasTouch: true,
  })
  let blocked = 0
  const deny = (route) => {
    blocked++
    return route.abort()
  }
  await context.route('**/*', deny)
  const page = await context.newPage()
  for (const [label, options] of cases) {
    const {
      address = url,
      html = form,
      ok,
      nested,
      mutate,
      payload,
      replay,
      wrongNonce,
      invalidNonce,
    } = options
    const fixtures = new Map([[address, html]])
    const outer = origin + '/offline-parent'
    if (nested) fixtures.set(outer, `<!doctype html><iframe src="${url}"></iframe>`)
    await page.route('**/*', (route) => {
      const req = route.request()
      if (!req.isNavigationRequest() || req.method() !== 'GET' || !fixtures.has(req.url()))
        return deny(route)
      const body = fixtures.get(req.url())
      fixtures.delete(req.url())
      return route.fulfill({
        body,
        contentType: 'text/html; charset=utf-8',
        headers: {
          'Content-Security-Policy':
            "default-src 'none'; script-src 'unsafe-inline'; frame-src 'self'; form-action 'none'; base-uri 'none'",
        },
      })
    })
    const errors = []
    page.on('pageerror', (err) => errors.push(err.name))
    await page.goto(nested ? outer : address)
    const target = nested ? page.frames()[1] : page.mainFrame()
    assert.equal(target.url(), address, label)
    await target.evaluate(observe, options)
    const installed = await target.evaluate(`(${adapter})(${JSON.stringify(invalidNonce ? '' : nonce)})`)
    assert.equal(installed, Boolean(ok || wrongNonce || mutate || payload), label)
    const out = await target.evaluate((args) => window.transfer(args), {
      token: wrongNonce ? nonce.split('').reverse().join('') : nonce,
      mutate,
      replay,
      payload,
    })
    assert.equal(out.ready, installed && !wrongNonce ? 1 : 0, label)
    assert.equal(out.verified, ok ? 1 : 0, label)
    assert.equal(out.submitted, ok ? 1 : 0, label)
    assert.equal(out.exact, Boolean(ok), label)
    if (!ok) assert.equal(out.unchanged, true, label)
    assert.deepEqual(errors, [], label)
    assert.equal(blocked, 0, label)
    assert.equal(fixtures.size, 0, label)
    await page.unroute('**/*')
    page.removeAllListeners('pageerror')
  }
  console.log(
    'Passed ' +
      cases.length +
      ' isolated student Webmail form checks. No external requests or account data.',
  )
} finally {
  await browser.close()
}
