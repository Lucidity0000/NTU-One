// Offline regression test. URLs are simulated by route.fulfill on a fresh, offline Chromium
// context. No real page, account, saved login, external resource or HTTP submit is used.
import { chromium } from '@playwright/test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'

const source = readFileSync(new URL('../cool-login.js', import.meta.url), 'utf8')
  .trim()
  .replace(/;$/, '')
const nonce = '0123456789abcdef0123456789abcdef'
const origin = 'https://adfs.ntu.edu.tw'
const target = '/adfs/ls/?SAMLRequest=fixture&SigAlg=offline&Signature=dummy'
const url = origin + target
const form = `<!doctype html><meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <form method="post" id="MainForm" action="${target.replaceAll('&', '&amp;')}">
    <input id="ContentPlaceHolder1_UsernameTextBox" name="ctl00$ContentPlaceHolder1$UsernameTextBox" type="text" maxlength="24">
    <input id="ContentPlaceHolder1_PasswordTextBox" name="ctl00$ContentPlaceHolder1$PasswordTextBox" type="password" maxlength="24">
    <input id="ContentPlaceHolder1_SubmitButton" name="ctl00$ContentPlaceHolder1$SubmitButton" type="submit" value="Sign in">
  </form>`

const cases = [
  ['normal', { success: true }],
  ['special characters, replay', { success: true, special: true, replay: true }],
  [
    'hidden state',
    {
      success: true,
      html: form.replace('    <input', '<input type="hidden" name="state" value="fixture"><input'),
    },
  ],
  ['other origin', { address: 'https://example.invalid' + target }],
  ['lookalike origin', { address: origin + '.example.invalid' + target }],
  ['other port', { address: origin + ':8443' + target }],
  ['non-HTTPS', { address: url.replace('https:', 'http:') }],
  ['other path', { address: url.replace('/adfs/ls/', '/other/') }],
  ...['SAMLRequest', 'SigAlg', 'Signature'].map((key) => {
    const u = new URL(url)
    u.searchParams.delete(key)
    return ['missing ' + key, { address: u.href }]
  }),
  ['nested frame', { nested: true }],
  ['other nonce', { wrongNonce: true }],
  ['extra page parameter', { address: url + '&extra=1' }],
  ['empty signature', { address: url.replace('Signature=dummy', 'Signature=') }],
  ['duplicate parameter', { address: url + '&Signature=dummy' }],
  ['other form ID', { html: form.replace('MainForm', 'Secondary') }],
  ['two forms', { html: form + '<form></form>' }],
  ['GET form', { html: form.replace('method="post"', 'method="get"') }],
  ['other submit origin', { html: form.replace('action="', 'action="https://example.invalid') }],
  ['other submit path', { html: form.replace('/adfs/ls/', '/other/') }],
  ['malformed action', { html: form.replace('action="', 'action="https://[') }],
  ['different signature', { html: form.replace('Signature=dummy', 'Signature=different') }],
  ['extra action parameter', { html: form.replace('Signature=dummy', 'Signature=dummy&amp;extra=1') }],
  ['new window', { html: form.replace('<form ', '<form target="_blank" ') }],
  ['button override', { html: form.replace('type="submit"', 'type="submit" formaction="/other"') }],
  ['button window', { html: form.replace('type="submit"', 'type="submit" formtarget="_blank"') }],
  ['additional challenge', { html: form.replace('</form>', '<input name="code"></form>') }],
  ['existing warning', { html: form + '<p role="alert">Review sign-in</p>' }],
  ['additional verification', { html: form + '<input autocomplete="one-time-code">' }],
  ['challenge marker', { html: form + '<div id="Captcha"></div>' }],
  ['nonempty username', { html: form.replace('type="text"', 'type="text" value="prefilled"') }],
  ['nonempty password', { html: form.replace('type="password"', 'type="password" value="fixture"') }],
  ['changed field ID', { html: form.replace('_UsernameTextBox', '_Other') }],
  ['changed field name', { html: form.replace('$PasswordTextBox', '$Other') }],
  ['changed input type', { html: form.replace('type="password"', 'type="text"') }],
  ['changed length', { html: form.replace('maxlength="24"', 'maxlength="23"') }],
  ['invisible password', { html: form.replace('type="password"', 'type="password" hidden') }],
  ['disabled submit', { html: form.replace('type="submit"', 'type="submit" disabled') }],
  ['read-only field', { html: form.replace('type="text"', 'type="text" readonly') }],
  ['changed target after ready', { mutate: 'target' }],
  ['reordered target after ready', { mutate: 'reordered' }],
  ['malformed target after ready', { mutate: 'malformed' }],
  ['replaced field after ready', { mutate: 'replacement' }],
  ['page navigation after ready', { mutate: 'location' }],
  ['extra challenge after ready', { mutate: 'challenge' }],
  ['prefill after ready', { mutate: 'prefill' }],
]

// A local submit listener prevents navigation. Keep the field values in this fixture only.
function observeForm(special) {
  const username = 'u00000000'
  const password = special ? `test&'<> "\\` + '中文🎓' : 'fixture-only'
  const f = document.forms[0]
  const [user, pass, button] = [...f.elements].filter((el) => el.type !== 'hidden')
  let submits = 0
  let exact = false
  let ready = 0
  let startUser = user.value
  const startPass = pass.value
  document.addEventListener(
    'submit',
    (event) => {
      event.preventDefault()
      submits++
      exact =
        event.target === f &&
        event.submitter === button &&
        user.value === username &&
        pass.value === password
    },
    true,
  )
  window.checkTransfer = async ({ token, mutate, replay }) => {
    const ports = []
    const send = () => {
      const { port1, port2 } = new MessageChannel()
      ports.push(port2)
      port2.onmessage = (e) => {
        if (e.data !== 'ready') return
        ready++
        if (mutate === 'target') f.action = 'https://example.invalid/changed'
        if (mutate === 'reordered') {
          const dest = new URL(f.action)
          dest.search = new URLSearchParams([...dest.searchParams].reverse()).toString()
          f.action = dest.href
        }
        if (mutate === 'malformed') f.action = 'https://['
        if (mutate === 'replacement') pass.replaceWith(pass.cloneNode())
        if (mutate === 'location') history.replaceState({}, '', '#other-stage')
        if (mutate === 'challenge') f.append(document.createElement('input'))
        if (mutate === 'prefill') startUser = user.value = 'already typed'
        const payload = JSON.stringify([username, password])
        port2.postMessage(payload)
        if (replay) port2.postMessage(payload)
      }
      window.postMessage(token, location.origin, [port1])
    }
    send()
    if (replay) send()
    // Allow the window and channel tasks to finish, including any duplicate submissions.
    await new Promise((resolve) => setTimeout(resolve, 150))
    for (const port of ports) port.close()
    return { ready, submits, exact, untouched: user.value === startUser && pass.value === startPass }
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
  for (const [label, scenario] of cases) {
    const { address = url, html = form, nested, success, special, replay, wrongNonce, mutate } = scenario
    const page = await context.newPage()
    const fixtures = new Map([[address, html]])
    const outer = origin + '/offline-parent'
    if (nested)
      fixtures.set(outer, `<!doctype html><iframe src="${url.replaceAll('&', '&amp;')}"></iframe>`)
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
            "default-src 'none'; frame-src 'self'; form-action 'none'; base-uri 'none'",
        },
      })
    })
    const errors = []
    page.on('pageerror', (e) => errors.push(e.name))
    await page.goto(nested ? outer : address)
    const frame = nested ? page.frames()[1] : page.mainFrame()
    assert.equal(frame.url(), address, label)
    await frame.evaluate(observeForm, Boolean(special))
    const installed = await frame.evaluate(`(${source})(${JSON.stringify(nonce)})`)
    assert.equal(typeof installed, 'boolean', label)
    if (success || mutate || wrongNonce) assert.equal(installed, true, label)
    const result = await frame.evaluate((args) => window.checkTransfer(args), {
      token: wrongNonce ? nonce.split('').reverse().join('') : nonce,
      mutate,
      replay,
    })
    if (success) {
      assert.equal(result.ready, 1, label)
      assert.equal(result.submits, 1, label)
      assert.equal(result.exact, true, label)
    } else {
      if (mutate) assert.equal(result.ready, 1, label)
      if (wrongNonce) assert.equal(result.ready, 0, label)
      assert.equal(result.submits, 0, label)
      assert.equal(result.untouched, true, label)
    }
    assert.deepEqual(errors, [], label)
    assert.equal(blocked, 0, label)
    assert.equal(fixtures.size, 0, label)
    await page.close()
  }
  console.log(
    'Passed ' + cases.length + ' isolated COOL form checks. No external requests or account data.',
  )
} finally {
  await browser.close()
}
