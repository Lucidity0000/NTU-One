// The browser is a fresh, offline Chromium process. Every URL below is a
// synthetic fixture fulfilled from memory, including the optional notice frame.
import { chromium } from '@playwright/test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'

const adapter = readFileSync(new URL('../myntu-login.js', import.meta.url), 'utf8')
  .trim()
  .replace(/;$/, '')
const nonce = '0123456789abcdef0123456789abcdef'
const origin = 'https://web2.cc.ntu.edu.tw'
const path = '/p/s/login2/p1.php'
const url = origin + path
const notice = 'https://ann.cc.ntu.edu.tw/asp/MContent.asp?id=fixture012345'
const frame = `<iframe name="I1" id="I1" src="${notice}"></iframe>`
const form = `<!doctype html><meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <form name="p1" action="p1.php" method="post">
    <input type="text" name="user" class="textfield">
    <input type="password" name="pass" class="textfield">
    <input type="submit" name="Submit" onclick="return verify1()" value="登入">
  </form>`
const mobile = `<!doctype html><meta charset="utf-8"><title>iNTU SSO</title>
  <div><div><form name="p1" action="p1.php" method="post">
    <input type="text" name="user" class="form-control" id="exampleInputEmail1" placeholder="NTU ID">
    <input type="password" name="pass" class="form-control" id="exampleInputPassword1" placeholder="Password">
    <button type="submit" class="submitbutton btn btn-default">確認送出 Submit</button>
    <button type="reset" class="resetbutton btn btn-default">清除重填 Reset</button>
  </div></form></div>`
const android = { html: mobile, noValidator: true }
const cases = [
  ['Grades & rank mobile SSO', { ...android, ok: true, replay: true }],
  ['Wrong mobile host', { ...android, address: 'https://example.invalid' + path }],
  ['Wrong mobile path', { ...android, address: origin + '/p/s/login2/p6.php' }],
  ['Mobile form in frame', { ...android, nested: true }],
  ...[
    ['Reset changed', 'type="reset"', 'type="submit"'],
    ['External submit', 'type="submit"', 'type="submit" formaction="https://example.invalid"'],
    ['Target changed', 'action="p1.php"', 'action="p6.php"'],
    ['Name changed', 'exampleInputEmail1', 'account'],
    ['Extra script', '</form>', '</form><script></script>'],
    ['Challenge', '</form>', '</form><div class="captcha"></div>'],
    ['OTP', '</form>', '</form><input autocomplete="one-time-code">'],
    ['Error', '</form>', '</form><div role="alert">Invalid</div>'],
    ['Prefilled', 'name="pass"', 'name="pass" value="filled"'],
    ['Unexpected buttons', '清除重填 Reset', 'Sign in'],
    ['Event handler', 'name="p1"', 'name="p1" onsubmit="return false"'],
    ['Hidden submit', 'type="submit"', 'type="submit" hidden'],
  ].map(([label, from, to]) => ['Mobile ' + label, { ...android, html: mobile.replace(from, to) }]),
  ...['target', 'password', 'validator', 'challenge', 'prefill', 'edit', 'pointer', 'hide'].map(
    (mutate) => ['Mobile changed after ready ' + mutate, { ...android, mutate }],
  ),
  ['Chinese form', { ok: true, html: form + frame }],
  ['English form and replay', { ok: true, replay: true, html: form.replace('登入', 'Login') + frame }],
  ['No notices', { ok: true }],
  ['Validator declines submission', { declined: true }],
  ['Missing validator', { noValidator: true }],
  ['Nested login', { nested: true }],
  ['Unrelated host', { address: 'https://example.invalid' + path }],
  ['COOL origin', { address: 'https://adfs.ntu.edu.tw' + path }],
  ['Lookalike origin', { address: origin + '.invalid' + path }],
  ['Alternate port', { address: origin + ':8443' + path }],
  ['Insecure', { address: url.replace('https:', 'http:') }],
  ['Initial redirect', { address: url.replace('p1.php', 'p6.php') }],
  ['Another path', { address: url.replace('/login2/', '/other/') }],
  ['Query', { address: url + '?next=fixture' }],
  ['Wrong nonce', { wrongNonce: true }],
  ['Malformed nonce', { invalidNonce: true }],
  ['Changed ID', { html: form.replace('<form ', '<form id="p1" ') }],
  ['Changed form name', { html: form.replace('name="p1"', 'name="p2"') }],
  ['Two forms', { html: form + '<form></form>' }],
  ['GET', { html: form.replace('method="post"', 'method="get"') }],
  [
    'Cross-origin post',
    { html: form.replace('action="p1.php"', 'action="https://example.invalid/p1.php"') },
  ],
  ['Other target', { html: form.replace('action="p1.php"', 'action="p6.php"') }],
  ['Action query', { html: form.replace('action="p1.php"', 'action="p1.php?step=1"') }],
  ['Missing target', { html: form.replace('action="p1.php"', '') }],
  ['Base element', { html: form + '<base href="/">' }],
  ['Window target', { html: form.replace('<form ', '<form target="_blank" ') }],
  ['Encoding changed', { html: form.replace('<form ', '<form enctype="multipart/form-data" ') }],
  ['Submit override', { html: form.replace('name="Submit"', 'name="Submit" formaction="p6.php"') }],
  ['Submit target', { html: form.replace('name="Submit"', 'name="Submit" formtarget="_blank"') }],
  ['Verification missing', { html: form.replace('onclick="return verify1()"', '') }],
  ['Verification changed', { html: form.replace('return verify1()', 'return true') }],
  ['Changed submit button', { html: form.replace('登入', 'Verify') }],
  ['Changed name', { html: form.replace('name="pass"', 'name="code"') }],
  ['Changed type', { html: form.replace('type="password"', 'type="text"') }],
  ['Changed field', { html: form.replace('name="user"', 'id="user" name="user"') }],
  ['Limit changed', { html: form.replace('name="pass"', 'name="pass" maxlength="18"') }],
  ['Existing username', { html: form.replace('name="user"', 'name="user" value="already"') }],
  ['Existing password', { html: form.replace('name="pass"', 'name="pass" value="fixture"') }],
  ['Invisible password', { html: form.replace('name="pass"', 'name="pass" hidden') }],
  ['Disabled button', { html: form.replace('name="Submit"', 'name="Submit" disabled') }],
  ['Read-only', { html: form.replace('name="user"', 'name="user" readonly') }],
  ['Extra hidden field', { html: form.replace('</form>', '<input type="hidden"></form>') }],
  ['Additional verification', { html: form.replace('</form>', '<input name="code"></form>') }],
  ['OTP', { html: form + '<input autocomplete="one-time-code">' }],
  ['CAPTCHA', { html: form + '<div id="Captcha"></div>' }],
  ['Error', { html: form + '<div role="alert">Retry</div>' }],
  ['Unexpected frame', { html: form + '<iframe srcdoc="Challenge"></iframe>' }],
  ['Another verification widget', { html: form + '<div class="challenge"></div>' }],
  ...[
    'target',
    'password',
    'validator',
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
  const [user, pass, button] = f.elements
  const name = 'u00000000'
  const secret = "fixture'&<>\\中文🎓"
  const startName = user.value
  let startPass = pass.value
  let ready = 0,
    verified = 0,
    submitted = 0,
    exact = false
  if (!options.noValidator) {
    window.verify1 = () => {
      verified++
      return !options.declined
    }
  }
  document.addEventListener(
    'submit',
    (e) => {
      e.preventDefault()
      submitted++
      exact = e.target === f && e.submitter === button && user.value === name && pass.value === secret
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
        if (mutate === 'validator') window.verify1 = () => true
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
    await new Promise((resolve) => setTimeout(resolve, 125))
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
  for (const [label, options] of cases) {
    const {
      address = url,
      html = form,
      ok,
      declined,
      nested,
      mutate,
      payload,
      replay,
      wrongNonce,
      invalidNonce,
    } = options
    const page = await context.newPage()
    const fixtures = new Map([[address, html]])
    if (html.includes(notice)) fixtures.set(notice, '<!doctype html>Offline notice')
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
            "default-src 'none'; script-src 'unsafe-inline'; frame-src 'self' https://ann.cc.ntu.edu.tw; form-action 'none'; base-uri 'none'",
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
    assert.equal(installed, Boolean(ok || declined || wrongNonce || mutate || payload), label)
    const out = await target.evaluate((args) => window.transfer(args), {
      token: wrongNonce ? nonce.split('').reverse().join('') : nonce,
      mutate,
      replay,
      payload,
    })
    assert.equal(out.ready, installed && !wrongNonce ? 1 : 0, label)
    assert.equal(out.verified, !options.noValidator && (ok || declined) ? 1 : 0, label)
    assert.equal(out.submitted, ok ? 1 : 0, label)
    assert.equal(out.exact, Boolean(ok), label)
    if (!ok && !declined) assert.equal(out.unchanged, true, label)
    assert.deepEqual(errors, [], label)
    assert.equal(blocked, 0, label)
    assert.equal(fixtures.size, 0, label)
    await page.close()
  }
  console.log(
    'Passed ' + cases.length + ' isolated myNTU form checks. No external requests or account data.',
  )
} finally {
  await browser.close()
}
