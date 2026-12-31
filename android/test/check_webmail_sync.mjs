// Completely synthetic mail folders, rendered in an isolated offline browser.
// No external request, account, operation on a real message or form submission.
import { chromium } from '@playwright/test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'

const script = readFileSync(new URL('../webmail-sync.js', import.meta.url), 'utf8')
  .trim()
  .replace(/;$/, '')
const origin = 'https://wmail1.cc.ntu.edu.tw'
const folderUrl = (id) => origin + '/rc/?_task=mail&_mbox=' + encodeURIComponent(id)
const messageUrl = folderUrl('INBOX') + '&_action=show&_uid=19'
const owner = '<nav id="taskmenu"><span class="username">fixture@ntu.edu.tw</span></nav>'
const mailbox = (names) =>
  '<ul id="mailboxlist">' +
  names.map((id) => '<li><a href="' + folderUrl(id) + '">' + id + '</a></li>').join('') +
  '</ul>'
const boxes = mailbox(['INBOX', 'Drafts', 'Sent', 'Junk', 'Trash', 'Study group', '社團'])
const row =
  '<tr class="unread"><td class="fromto">Instructor</td><td class="subject"><span class="subject"><a href="' +
  messageUrl +
  '">Office hours</a></span></td><td class="date">Today</td></tr>'
const table = (rows) => '<table id="messagelist"><tbody>' + rows + '</tbody></table>'
const list = owner + boxes + table(row)
const env = { task: 'mail', mailbox: 'INBOX', messagecount: 1 }
const open = { folder: 'INBOX', uid: '19' }
const browser = await chromium.launch({
  executablePath:
    process.env.CHROMIUM_PATH || (existsSync('/usr/bin/chromium') ? '/usr/bin/chromium' : undefined),
  args: ['--host-resolver-rules=MAP * ~NOTFOUND', '--disable-background-networking'],
})
try {
  const ctx = await browser.newContext({
    offline: true,
    serviceWorkers: 'block',
    viewport: { width: 390, height: 780 },
  })
  const page = await ctx.newPage()
  let supplied,
    blocked = 0,
    runs = 0
  const errors = []
  page.on('pageerror', (e) => errors.push(e.name))
  await ctx.route('**/*', (route) => {
    const req = route.request()
    if (req.isNavigationRequest() && req.method() === 'GET' && supplied && req.url() === supplied.url) {
      const { html } = supplied
      supplied = null
      return route.fulfill({
        body: '<!doctype html><meta charset="utf-8">' + html,
        contentType: 'text/html; charset=utf-8',
        headers: { 'Content-Security-Policy': "default-src 'none'; form-action 'none'; base-uri 'none'" },
      })
    }
    blocked++
    return route.abort()
  })
  async function run(html = list, request = {}, address = folderUrl('INBOX'), opts = {}) {
    supplied = { html, url: address }
    await page.goto(address)
    await page.evaluate(
      (e) => {
        window.rcmail = { env: e }
        window.clicks = 0
        window.addEventListener(
          'click',
          (e) => {
            e.preventDefault()
            window.clicks++
          },
          true,
        )
      },
      { ...env, ...opts },
    )
    const r = await page.evaluate(
      '(' + script + ')(' + JSON.stringify({ provider: 0, folder: '', uid: '', ...request }) + ')',
    )
    assert.equal(supplied, null)
    assert.equal(blocked, 0)
    assert.deepEqual(errors, [])
    assert.equal(await page.evaluate(() => window.clicks), 0)
    assert.equal(page.url(), address)
    runs++
    return r
  }
  const first = await run()
  assert.deepEqual(await run(owner, { identify: true }), { status: 'verified', owner: 'fixture' })
  assert.equal((await run(list, {}, folderUrl('INBOX') + '&_action=delete')).status, 'unsupported')
  assert.equal((await run(owner + boxes + table(''), open)).status, 'wait')
  const nested = await run(
    owner +
      boxes.replace(
        '</li>',
        '<ul><li><a href="/rc/?_task=mail&_mbox=INBOX.Child">Nested</a></li></ul></li>',
      ) +
      table(
        row
          .replace('<span class="subject"><a', '<span class="sender">Instructor</span><a class="subject"')
          .replace('</a></span>', '</a>')
          .replace('Office hours', '\ufeffOffice hours\u200f'),
      ),
  )
  assert.deepEqual(nested.rows[0], first.rows[0])
  assert.equal(nested.folders[1].id, 'INBOX.Child')
  assert.equal(first.status, 'folder')
  assert.equal(first.owner, 'fixture')
  assert.equal(first.current, 'INBOX')
  assert.equal(first.rows.length, 1)
  assert.deepEqual(
    first.folders.map((f) => f.kind),
    ['inbox', 'drafts', 'sent', 'junk', 'trash', '', ''],
  )
  assert.deepEqual(first.rows[0], {
    id: '19',
    from: 'Instructor',
    subject: 'Office hours',
    preview: '',
    date: 'Today',
    unread: true,
  })
  const withPreview = await run(
    list.replace(
      '</a></span>',
      '</a><span class="snippet"> 明天\n 上課 &amp; review <script>bad()</script></span></span>',
    ),
  )
  assert.deepEqual(withPreview.rows[0], { ...first.rows[0], preview: '明天 上課 & review' })
  const hidden = await run(list.replace('</tr>', '<td class="preview" hidden>private</td></tr>'))
  assert.equal(hidden.rows[0].preview, '')
  const limited = await run(list.replace('</tr>', '<td class="preview">' + 'z'.repeat(450) + '</td></tr>'))
  assert.equal(limited.rows[0].preview, 'z'.repeat(160))
  const unicode = await run(
    list.replace('</tr>', '<td class="snippet">' + '文'.repeat(159) + '📚</td></tr>'),
  )
  assert.equal(unicode.rows[0].preview, '文'.repeat(159))
  const unrelatedLink = await run(
    list
      .replace('<span class="subject">', '<span class="subject"><span class="preview">')
      .replace('</a></span>', '</a></span></span>'),
    open,
  )
  assert.equal(unrelatedLink.status, 'missing')
  for (const folder of first.folders.slice(1)) {
    const route = await run(list, { folder: folder.id })
    assert.equal(route.status, 'navigate')
    assert.equal(route.next, folderUrl(folder.id))
  }
  const empty = await run(owner + boxes + table(''), { folder: 'Junk' }, folderUrl('Junk'), {
    mailbox: 'Junk',
    messagecount: 0,
  })
  assert.equal(empty.status, 'folder')
  assert.deepEqual(empty.rows, [])
  assert.equal((await run(list, open)).next, messageUrl)
  const contents = await run(
    owner + '<div id="messagebody">Plain <b>text</b><script>window.bad=1</script></div>',
    open,
    messageUrl,
  )
  assert.equal(contents.status, 'message')
  assert.equal(contents.body, 'Plain text')
  assert.equal((await run(list.replace(owner, ''))).status, 'identity')
  assert.equal(
    (await run(list.replace('fixture@ntu.edu.tw', 'fixture@ccms.ntu.edu.tw'))).status,
    'identity',
  )
  assert.equal((await run(list.replace('fixture@ntu.edu.tw', 'fixture@msa.ntu.edu.tw'))).owner, 'fixture')
  assert.equal(
    (await run(list.replace('fixture@ntu.edu.tw', 'unrelated@invalid.example'))).status,
    'identity',
  )
  assert.equal(
    (await run(list.replace('class="username"', 'class="username" title="another@ntu.edu.tw"'))).status,
    'identity',
  )
  assert.equal((await run(list, { folder: 'Sent' }, folderUrl('Sent'))).status, 'wait')
  assert.equal((await run(list, {}, undefined, { username: 'other' })).status, 'identity')
  assert.equal(
    (await run(list.replace(owner, ''), {}, undefined, { username: 'fixture' })).owner,
    'fixture',
  )
  assert.equal((await run(list + '<input type="password">')).status, 'login')
  assert.equal((await run(list + '<div id="captcha"></div>')).status, 'login')
  assert.equal((await run(list, {}, 'https://example.invalid/rc/')).status, 'unsupported')
  assert.equal((await run(list, {}, 'https://wmail1.cc.ntu.edu.tw.invalid/rc/')).status, 'unsupported')
  assert.equal((await run(list, {}, origin + '/other/')).status, 'unsupported')
  assert.equal((await run(list, { folder: 'unknown' })).status, 'missing')
  assert.equal((await run(list, { folder: 'INBOX', uid: '999' })).status, 'missing')
  for (const href of [
    folderUrl('Sent') + '&_action=delete',
    folderUrl('Sent') + '&_token=x',
    folderUrl('Sent') + '&_mbox=one',
    folderUrl('Sent') + '#x',
    folderUrl('Sent').replace(origin, 'https://example.invalid'),
    folderUrl('Sent').replace('/rc/', '/imp/'),
    folderUrl('Sent').replace('https:', 'http:'),
    'javascript:void(0)',
  ]) {
    const result = await run(list.replace(folderUrl('Sent'), href), { folder: 'Sent' })
    assert.equal(result.status, 'missing')
  }
  for (const href of [
    messageUrl + '&_uid=3',
    messageUrl.replace('show', 'delete'),
    messageUrl.replace('show', 'move'),
    messageUrl.replace('INBOX', 'Sent'),
    messageUrl.replace(origin, 'https://example.invalid'),
  ]) {
    assert.equal((await run(list.replace(messageUrl, href), open)).status, 'missing')
  }
  const large = await run(owner + boxes + table(row.replace(messageUrl, '#').repeat(60)))
  assert.equal(large.rows.length, 48)
  assert(large.more)
  const excessive = await run(
    owner + mailbox(['INBOX', ...Array.from({ length: 60 }, (_, i) => 'Box' + i)]) + table(row),
  )
  assert.equal(excessive.folders.length, 48)
  assert(excessive.partial)
  const horde =
    '<div id="horde-user">fixture</div><div id="folderTree"><a href="/imp/mailbox.php?mailbox=INBOX">Inbox</a>' +
    '<a href="/imp/mailbox.php?mailbox=Sent">Sent</a></div><table id="messages"><tr><td class="subject">' +
    '<a href="/imp/message.php?mailbox=INBOX&index=19">Sample</a></td></tr></table>'
  const staff = await run(horde, { provider: 1 }, origin + '/imp/mailbox.php?mailbox=INBOX')
  assert.equal(staff.status, 'folder')
  assert.equal(staff.rows[0].id, '19')
  const staffPreview = await run(
    horde.replace('</tr>', '<td class="msgPreview">Please read the syllabus.</td></tr>'),
    { provider: 1 },
    origin + '/imp/mailbox.php?mailbox=INBOX',
  )
  assert.equal(staffPreview.rows[0].preview, 'Please read the syllabus.')
  console.log(
    'PASS  ' + runs + ' synthetic Webmail folder and message checks. No external requests or clicks.',
  )
} finally {
  await browser.close()
}
