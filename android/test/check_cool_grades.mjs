// Chromium sees synthetic student grade tables only. Navigation is fulfilled locally.
import { chromium } from '@playwright/test'
import assert from 'node:assert/strict'
import { existsSync, readFileSync } from 'node:fs'

const reader = readFileSync(new URL('../cool-grades.js', import.meta.url), 'utf8').trim()
assert.ok(reader.endsWith('}'))
const base = 'https://cool.ntu.edu.tw/courses/54/grades'
const table = (rows, attrs = '') =>
  '<table id="grades_summary" ' + attrs + '><tbody>' + rows + '</tbody></table>'
const row = (id, score, attrs = '', name = 'Natural Language Processing') =>
  '<tr class="student_assignment assignment_' +
  id +
  '" id="submission_9' +
  id +
  '" ' +
  attrs +
  '>' +
  '<th class="title"><a href="/courses/54/assignments/' +
  id +
  '/submissions/72">' +
  name +
  '</a><div class="context">unrelated</div></th>' +
  '<td class="assignment_score">' +
  score +
  '</td></tr>'
const sample = table(
  row(
    1,
    '<span class="score_holder"><span class="grade">18.5</span> / 20</span>' +
      '<span class="original_score">200</span><span class="student_entered_score"></span><input value="secret">',
    'data-assignment-group-id="17"',
  ) +
    row(2, '0 / 100') +
    row(3, '– / 3') +
    row(4, '<button class="grade" value="xyz">7</button> out of 10'),
  'data-student-id="72" data-course-id="54"',
)
const browser = await chromium.launch({
  executablePath:
    process.env.CHROMIUM_PATH || (existsSync('/usr/bin/chromium') ? '/usr/bin/chromium' : undefined),
  args: ['--host-resolver-rules=MAP * ~NOTFOUND', '--disable-background-networking'],
})
try {
  const ctx = await browser.newContext({
    offline: true,
    serviceWorkers: 'block',
    viewport: { width: 384, height: 800 },
  })
  let supplied,
    blocked = 0,
    checks = 0
  const page = await ctx.newPage()
  const errors = []
  page.on('pageerror', (e) => errors.push(e.message))
  await ctx.route('**/*', (route) => {
    const req = route.request()
    if (!supplied || req.url() !== supplied.url || req.method() !== 'GET' || !req.isNavigationRequest()) {
      blocked++
      return route.abort()
    }
    const body = '<!doctype html><meta charset="utf-8">' + supplied.html
    supplied = null
    return route.fulfill({
      body,
      contentType: 'text/html; charset=utf-8',
      headers: {
        'Content-Security-Policy':
          "default-src 'none'; frame-src 'self'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'",
      },
    })
  })
  const inspect = (frame = page, args = ['54', '72']) => {
    checks++
    return frame.evaluate('(' + reader + '\n)(...' + JSON.stringify(args) + ')')
  }
  async function run(html = sample, url = base) {
    supplied = { url: url.split('#')[0], html }
    await page.goto(url)
    assert.equal(supplied, null)
    await page.evaluate(() => {
      window.clicks = 0
      addEventListener('click', () => window.clicks++, true)
    })
    const result = await inspect()
    assert.equal(await page.evaluate(() => window.clicks), 0)
    assert.equal(page.url(), url)
    return result
  }
  const r = await run()
  assert.ok(r && r.includes('18.5') && r.includes('data-group-id="17"'))
  assert.ok(r.includes('>0</span>') && r.includes('/ 3<') && r.includes('>7</span>'))
  assert.equal((r.match(/<tr /g) || []).length, 4)
  assert.doesNotMatch(r, /unrelated|secret|200|button|xyz|script|input/)
  await page.evaluate(() => {
    Object.defineProperty(document, 'visibilityState', { value: 'hidden' })
    document.hasFocus = () => false
  })
  assert.equal(await inspect(), r)
  for (const args of [
    ['054', '72'],
    ['54', '72?'],
    ['-1', '72'],
    ['54', '0'],
  ])
    assert.equal(await inspect(page, args), null)
  for (const suffix of ['/', '/72', '/72/']) assert.equal(await run(sample, base + suffix), r)
  for (const url of [
    base + '?a=b',
    base + '#test',
    base + '/73',
    base + '/72/path',
    base.replace('54', '55'),
    base.replace('https:', 'http:'),
    base.replace('edu.tw', 'edu.tw.example.org'),
  ])
    assert.equal(await run(sample, url), null)
  for (const html of [
    sample + sample,
    sample + '<input type=password>',
    sample + '<input autocomplete=one-time-code>',
    sample.replace('data-course-id="54"', 'data-course-id="99"'),
    sample.replace('data-student-id="72"', 'data-student-id="40"'),
    sample.replaceAll('submissions/72', 'submissions/83'),
    sample.replaceAll('/courses/54', '/courses/22'),
    sample.replaceAll('/courses/54', 'https://example.org/courses/54'),
    sample.replaceAll('class="title"', 'class="title" data-user-id="90"'),
    '<div style="opacity:0">' + sample + '</div>',
    '<style>tr {display:none}</style>' + sample,
  ])
    assert.equal(await run(html), null)
  const protectedRows = table(
    row(1, '<span style="opacity:0">821</span> / 50') +
      row(2, '<span class="changed">871</span> / 100') +
      row(3, '<span class="what_if_score">912</span> / 100') +
      row(4, '842 / 100', 'data-posted=false') +
      row(5, '976 / 100', 'hidden') +
      row(6, '<span aria-hidden=true>937</span><span class="points_possible">100</span>') +
      row(7, '<span class="secret">811</span> / 90') +
      row(8, '<span hidden>731</span> / 80'),
  )
  const hidden = await run('<style>.secret{visibility:hidden}</style>' + protectedRows)
  assert.doesNotMatch(hidden, /821|871|912|842|976|937|811|731|class="grade"/)
  assert.ok(hidden.includes('/ 50<'))
  const late = table(row(11, '17 / 20', '', 'NLP &lt;tag&gt; &amp; 分詞'))
  assert.equal(await run('<main></main>'), null)
  await page.evaluate((s) => (document.querySelector('main').innerHTML = s), late)
  assert.match(await inspect(), /NLP &lt;tag&gt; &amp; 分詞/)
  const limit = await run(
    table(Array.from({ length: 610 }, (_, i) => row(i + 1, '3 / 5', '', '&amp;'.repeat(400))).join('')),
  )
  assert.ok(
    limit.length <= 300000 && limit.endsWith('</table>') && (limit.match(/<tr /g) || []).length <= 500,
  )
  await run('<iframe></iframe>')
  supplied = { url: base, html: sample }
  const frame = page.frames()[1]
  await frame.goto(base)
  assert.equal(await inspect(frame), null)
  assert.equal(blocked, 0)
  assert.deepEqual(errors, [])
  console.log('PASS ' + checks + ' offline rendered COOL grade checks. No external requests or clicks.')
} finally {
  await browser.close()
}
