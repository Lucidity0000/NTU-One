// Offline fixtures for the post-login navigation helper. No credentials or mail.
import { chromium } from '@playwright/test'
import { existsSync, readFileSync } from 'node:fs'
import assert from 'node:assert/strict'

const source = readFileSync(new URL('../webmail-folder.js', import.meta.url), 'utf8')
  .trim()
  .replace(/;$/, '')
const base = 'https://wmail1.cc.ntu.edu.tw'
const homes = [base + '/rc/?_task=mail', base + '/imp/mailbox.php']
const rc = '/rc/?_task=mail&_mbox=Drafts'
const imp = '/imp/mailbox.php?mailbox=Drafts'
const link = (path, text = 'Drafts', attributes = '') =>
  `<a href="${path.replaceAll('&', '&amp;')}" ${attributes}>${text}</a>`
const menu = (provider, entries, id) =>
  `<ul id="${id || (provider === 0 ? 'mailboxlist' : 'folderTree')}">${entries}</ul>`

const cases = []
function test(label, provider, html, expected, options = {}) {
  cases.push({ label, provider, html, expected, ...options })
}
const labels = [
  ['drafts', 'Drafts', '草稿匣'],
  ['sent', 'Sent Items', '寄件備份'],
  ['junk', 'Junk E-mail', '垃圾郵件'],
  ['trash', 'Deleted Items', '垃圾桶'],
]
const sidebars = ['folderTree', 'horde-sidebar', 'imp-sidebar', 'folderlist']
for (const [i, [box, en, zh]] of labels.entries()) {
  const path = '/rc/?_task=mail&_mbox=INBOX.' + encodeURIComponent(en)
  const horde = '/imp/mailbox.php?mailbox=INBOX%2F' + encodeURIComponent(zh) + '&page=1'
  const other = '/rc/index.php?_task=mail&_mbox=label' + i
  test('Roundcube ' + en, 0, menu(0, link(path, en + ' <span>(2)</span>')), true, {
    box,
    destination: path,
  })
  test('Roundcube ' + zh, 0, menu(0, link(other, zh + ' (12)')), true, { box, destination: other })
  test('Horde ' + zh, 1, menu(1, link(horde, zh), sidebars[i]), true, { box, destination: horde })
  const english = '/imp/index.php?mbox=folder-' + i
  test('Horde ' + en, 1, menu(1, link(english, en)), true, { box, destination: english })
  test(
    'Special use ' + box,
    0,
    menu(0, `<li class="mailbox ${box}">${link(other, 'Custom name')}</li>`),
    true,
    { box, destination: other },
  )
}

const good = menu(0, link(rc))
const classic = menu(1, link(imp))
test(
  'Duplicate destination and relative links',
  0,
  menu(0, link(rc) + link('?_task=mail&_mbox=Drafts', 'Drafts', 'target="_self"')),
  true,
  { destination: rc },
)
test('Webmail error', 0, '<div id="messagestack"><p class="error">Cannot sign in</p></div>' + good, null)
test('Already selected', 0, good, true, { address: base + rc })
test('Ignore malformed link', 0, menu(0, link('https://[') + link(rc)), true, { destination: rc })
test('Outside navigation list', 0, `<article>${link(rc)}</article>`, false)
test('Two valid destinations', 0, menu(0, link(rc) + link(rc.replace('Drafts', 'INBOX.Drafts'))), false)
test('Conflicting special use', 0, menu(0, `<li class="mailbox sent">${link(rc)}</li>`), false)
test('Conflicting name', 1, menu(1, link(imp.replace('Drafts', 'Trash'))), false)
test('Unrelated folder', 0, menu(0, link(rc.replace('Drafts', 'School'), 'School')), false)
test('No folders', 1, '<main>Loading</main>', false)
for (const [provider, html] of [
  [0, good],
  [1, classic],
]) {
  const home = homes[provider]
  test('Unsupported folder', provider, html, null, { box: 'inbox' })
  test('Nested page', provider, html, null, { nested: true })
  test('Cross-service', provider, html, null, { address: homes[1 - provider] })
  test('Wrong path', provider, html, null, { address: home.replace(base + '/', base + '/other/') })
  test('Wrong host', provider, html, null, { address: home.replace('.tw/', '.tw.invalid/') })
  test('Wrong port', provider, html, null, { address: home.replace('.tw/', '.tw:8443/') })
  test('Insecure page', provider, html, null, { address: home.replace('https:', 'http:') })
  test('Login field', provider, '<input type="password">' + html, null)
  test(
    'Login form',
    provider,
    `<form id="${provider === 0 ? 'login-form' : 'imp_login'}"></form>${html}`,
    null,
  )
  test('Invalid field', provider, '<input aria-invalid="true">' + html, null)
  test('Challenge widget', provider, '<div class="g-recaptcha"></div>' + html, null)
  test('OTP', provider, '<input autocomplete="one-time-code">' + html, null)
  test('CAPTCHA', provider, '<iframe src="/captcha"></iframe>' + html, null, { captcha: true })
}
test('Unsupported provider', 2, good, null, { address: homes[0] })
for (const attrs of ['target="_blank"', 'aria-disabled="true"', 'download'])
  test('Blocked attribute ' + attrs, 0, menu(0, link(rc, 'Drafts', attrs)), false)
for (const [provider, paths] of [
  [
    0,
    [
      'javascript:void(0)',
      'https://example.invalid' + rc,
      'http://wmail1.cc.ntu.edu.tw' + rc,
      'https://wmail1.cc.ntu.edu.tw:8443' + rc,
      imp,
      '/rc/delete.php?_task=mail&_mbox=Drafts',
      '/rc/?_task=settings&_mbox=Drafts',
      '/rc/?_task=mail&_mbox=',
      '/rc/?_task=mail&_mbox=%20%20',
      '/rc/?_task=mail&_mbox=Drafts%0a',
      rc + '&_action=delete',
      rc + '&_uid=10',
      rc + '&_task=logout',
      rc + '&_mbox=Sent',
      rc + '#action',
    ],
  ],
  [
    1,
    [
      rc,
      '/imp/message.php?mailbox=Drafts',
      imp + '&actionID=delete',
      imp + '&token=ignored',
      imp + '&mailbox=Sent',
      imp + '&mbox=Sent',
      imp + '&page=delete',
      imp + '&page=1&page=2',
      imp + '#action',
    ],
  ],
])
  for (const [i, path] of paths.entries())
    test('Blocked URL ' + i + ' ' + path, provider, menu(provider, link(path)), false)

// Observe DOM changes and attempts to click links or submit forms. The allowed
// action is one GET of the exact fixture URL, with no page event handlers fired.
const instrument = `(box,provider) => {
  let events=0
  const cancel=e=>{events++;e.preventDefault()}
  for(const name of ['click','submit','change','input']) document.addEventListener(name,cancel,true)
  const observer=new MutationObserver(()=>{})
  observer.observe(document,{childList:true,attributes:true,characterData:true,subtree:true})
  const before=[document.cookie,localStorage.length,sessionStorage.length]
  const value=(${source}\n)(box,provider)
  const changed=observer.takeRecords().length>0 || before.some((x,i)=>x!==[document.cookie,localStorage.length,sessionStorage.length][i])
  observer.disconnect()
  return {value,events,changed}
}`

const browser = await chromium.launch({
  executablePath:
    process.env.CHROMIUM_PATH || (existsSync('/usr/bin/chromium') ? '/usr/bin/chromium' : undefined),
  args: ['--host-resolver-rules=MAP * ~NOTFOUND', '--disable-background-networking'],
})
try {
  const context = await browser.newContext({
    offline: true,
    serviceWorkers: 'block',
    isMobile: true,
    hasTouch: true,
    viewport: { width: 384, height: 750 },
  })
  let blocked = 0
  const deny = (route) => {
    blocked++
    return route.abort()
  }
  await context.route('**/*', deny)
  const failures = []
  const page = await context.newPage()
  const errors = []
  const fixtures = new Map()
  page.on('pageerror', (err) => errors.push(err.name))
  await page.route('**/*', (route) => {
    const req = route.request()
    if (!req.isNavigationRequest() || req.method() !== 'GET' || !fixtures.has(req.url())) return deny(route)
    const body = fixtures.get(req.url())
    fixtures.delete(req.url())
    return route.fulfill({
      body: '<!doctype html><meta charset="utf-8">' + body,
      contentType: 'text/html; charset=utf-8',
      headers: {
        'Content-Security-Policy':
          "default-src 'none'; frame-src 'self'; form-action 'none'; base-uri 'none'",
      },
    })
  })
  for (const {
    label,
    provider,
    html,
    expected,
    box = 'drafts',
    address = homes[provider],
    nested,
    captcha,
    destination,
  } of cases) {
    const outer = base + '/offline'
    fixtures.clear()
    fixtures.set(address, html)
    if (nested) fixtures.set(outer, `<iframe src="${address}"></iframe>`)
    if (captcha) fixtures.set(base + '/captcha', '<p>Challenge</p>')
    if (destination) fixtures.set(base + destination, '<p>Selected folder</p>')
    errors.length = 0
    const start = blocked
    try {
      await page.goto(nested ? outer : address)
      const frame = nested ? page.frames()[1] : page.mainFrame()
      assert.equal(frame.url(), address)
      const outcome = await frame.evaluate(
        '(' + instrument + ')(...' + JSON.stringify([box, provider]) + ')',
      )
      assert.deepEqual(outcome, { value: expected, events: 0, changed: false })
      if (destination) await page.waitForURL(base + destination, { timeout: 3000 })
      assert.equal(frame.url(), destination ? base + destination : address)
      assert.deepEqual(errors, [])
      assert.equal(fixtures.size, 0)
      assert.equal(blocked, start)
    } catch (error) {
      failures.push([provider, label, error.message.slice(0, 200)])
      await page.goto('about:blank').catch(() => {})
    }
  }
  assert.equal(failures.length, 0, JSON.stringify(failures, null, 2))
  assert.equal(blocked, 0)
  console.log(`Passed ${cases.length} offline Webmail folder checks. No external traffic.`)
} finally {
  await browser.close()
}
