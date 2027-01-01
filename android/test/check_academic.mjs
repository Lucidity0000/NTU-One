// Offline rendering tests for the same script evaluated by AcademicReader.
// Every navigation is fulfilled at most once from synthetic, in-memory HTML.
import { chromium } from '@playwright/test'
import { existsSync, readFileSync } from 'node:fs'
import assert from 'node:assert/strict'

const reader = readFileSync(new URL('../academic.js', import.meta.url), 'utf8')
  .trim()
  .replace(/;$/, '')
const grades = 'https://if190.aca.ntu.edu.tw/graderanking/index'
const portfolio = 'https://portal.aca.ntu.edu.tw/eportfolio/'
const sample = '<table><tr><th>Grade</th><td>A</td></tr></table>'
const menu = `<nav>
  <div style="display:none">
    <a href="overview"><span data-i18n="menu-1-1">基本資料</span></a>
    <a data-i18n="menu-2-1" href="learning">學習足跡</a>
    <a href="ignored">隱藏課程</a>
  </div>
  <a href="clubs">社團歷程</a>
  <a href="clubs">社團歷程</a>
</nav>`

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
  let blocked = 0,
    checks = 0
  const deny = (route) => {
    blocked++
    return route.abort()
  }
  await context.route('**/*', deny)
  const page = await context.newPage()
  const fixtures = new Map(),
    errors = []
  page.on('pageerror', (e) => errors.push(e.name))
  await page.route('**/*', (route) => {
    const req = route.request()
    if (!req.isNavigationRequest() || req.method() !== 'GET' || !fixtures.has(req.url())) return deny(route)
    const body = fixtures.get(req.url())
    fixtures.delete(req.url())
    return route.fulfill({
      body:
        '<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">' +
        body,
      contentType: 'text/html; charset=utf-8',
      headers: {
        'Content-Security-Policy':
          "default-src 'none'; style-src 'unsafe-inline'; frame-src 'self'; form-action 'none'; base-uri 'none'",
      },
    })
  })
  async function load(url, body) {
    fixtures.set(url, body)
    await page.goto(url)
    assert.equal(page.url(), url)
    assert.equal(fixtures.size, 0)
  }
  function inspect(kind, index, label, target = page) {
    // Serialize arguments as in AcademicReader, including apostrophes and quotes.
    const args = index === undefined ? [kind] : [kind, index, label]
    return target.evaluate('(' + reader + '\n)(...' + JSON.stringify(args) + ')')
  }
  async function expectPage(url, html, kind, expected) {
    await load(url, html)
    assert.deepEqual(await inspect(kind), expected, kind + ' at ' + url)
    checks++
  }

  await expectPage(
    grades,
    `<title>成績與名次</title>
    <dl><dt>平均績點</dt><dd>3.91</dd></dl>
    <p>系排名：8 / 102</p>
    <table><caption>114 學年度　第一學期</caption>
      <tr><td>科目代號</td><td>課程名稱</td><td>學分</td><td>成績</td></tr>
      <tr><td>CS101</td><td>資料結構</td><td>3</td><td>A+</td></tr>
      <tr><td>CS102</td><td>演算法</td><td>2</td><td></td></tr>
    </table>
    <h2>歷年成績</h2><table>
      <tr><th>排名</th><td>7 / 120</td><th>修得學分</th><td>39</td></tr>
    </table>`,
    'grades',
    {
      kind: 'grades',
      actions: [],
      cut: false,
      groups: [
        {
          name: '',
          keys: [],
          rows: [
            ['平均績點', '3.91'],
            ['系排名', '8 / 102'],
          ],
        },
        {
          name: '114 學年度 第一學期',
          keys: ['科目代號', '課程名稱', '學分', '成績'],
          rows: [
            ['CS101', '資料結構', '3', 'A+'],
            ['CS102', '演算法', '2', ''],
          ],
        },
        {
          name: '歷年成績',
          keys: [],
          rows: [
            ['排名', '7 / 120'],
            ['修得學分', '39'],
          ],
        },
      ],
    },
  )

  await expectPage(
    grades,
    `<section>
    <div><span class="stat-label">Cumulative GPA</span><b>3.70</b></div>
    <p>Department rank: 10 / 135</p><p>Department rank: 10 / 135</p>
    <h3>Spring grades</h3>
    <table><thead><tr><th>Course name</th><th>Credits</th><th>Grade</th></tr></thead>
      <tr><td>Arts &amp; Design</td><td>2</td><td>A-</td></tr>
      <tr><td>Intro to AI</td><td>0</td><td>Pending</td></tr>
    </table>
  </section>`,
    'grades',
    {
      kind: 'grades',
      actions: [],
      cut: false,
      groups: [
        {
          name: '',
          keys: [],
          rows: [
            ['Cumulative GPA', '3.70'],
            ['Department rank', '10 / 135'],
          ],
        },
        {
          name: 'Spring grades',
          keys: ['Course name', 'Credits', 'Grade'],
          rows: [
            ['Arts & Design', '2', 'A-'],
            ['Intro to AI', '0', 'Pending'],
          ],
        },
      ],
    },
  )

  // The compact menu may start collapsed on a phone. Only known menu IDs
  // remain discoverable there. Repeated links don't duplicate native actions.
  await expectPage(portfolio, menu, 'portfolio', {
    kind: 'portfolio',
    groups: [],
    actions: ['基本資料', '學習足跡', '社團歷程'],
    cut: false,
  })
  await expectPage(
    portfolio + 'learning',
    menu +
      `<main>
    <div><span data-i18n="basic-info-major">主修</span><span>化學系</span></div>
    <table><caption>活動紀錄</caption>
      <tr><th>活動名稱</th><th>類別</th></tr>
      <tr><td>校園導覽</td><td>服務學習</td></tr>
    </table>
  </main><section><h2>學習歷程</h2><div class="record">專題海報展</div></section>`,
    'portfolio',
    {
      kind: 'portfolio',
      actions: ['基本資料', '社團歷程'],
      cut: false,
      groups: [
        { name: '', keys: [], rows: [['主修', '化學系']] },
        { name: '活動紀錄', keys: ['活動名稱', '類別'], rows: [['校園導覽', '服務學習']] },
        { name: '學習歷程', keys: [], rows: [['專題海報展']] },
      ],
    },
  )

  await expectPage(
    portfolio,
    `<nav>
    <a href="advisor">Advisor's office</a><a href="credits">Graduation credits</a>
    <a href="other">Contact</a></nav>
    <section><h1>Learning footprint</h1>
      <div class="activity-item">Robotics club</div>
      <div class="activity-item">Campus tour</div>
      <div class="activity-item">Campus tour</div>
    </section>
    <h2>Learning history</h2>
    <div role="grid">
      <div role="row"><b role="columnheader">Course title</b><b role="columnheader">Term</b></div>
      <div role="row"><span role="gridcell">Anthropology</span><span role="cell">114-2</span></div>
    </div>`,
    'portfolio',
    {
      kind: 'portfolio',
      actions: ["Advisor's office", 'Graduation credits'],
      cut: false,
      groups: [
        { name: 'Learning history', keys: ['Course title', 'Term'], rows: [['Anthropology', '114-2']] },
        { name: 'Learning footprint', keys: [], rows: [['Robotics club'], ['Campus tour']] },
      ],
    },
  )

  await expectPage(portfolio, `<main>
      <div class="info"><span data-i18n="teacher-info-name">導師姓名：</span>徐老師</div>
      <div><span data-i18n="club-position">職別</span><span data-i18n="club-title">職稱</span></div>
      <h2>社團經歷</h2><table><tr><th>學年期</th><th>社團名稱</th><th>職稱</th></tr>
      <tr><td rowspan="2">114-2</td><td>棋社</td><td>社長</td></tr><tr><td>電影社</td><td>社員</td></tr></table>
      <h3>服務學習</h3><div class="activity-item"><a href="#">校園導覽</a></div>
      <div class="overlay"><div class="activity-item">Private dialog</div></div></main>`, 'portfolio', {
      kind: 'portfolio', actions: [], cut: false, groups: [
          {name:'',keys:[],rows:[['導師姓名','徐老師']]},
          {name:'社團經歷',keys:['學年期','社團名稱','職稱'],rows:[['114-2','棋社','社長'],['114-2','電影社','社員']]},
          {name:'服務學習',keys:[],rows:[['校園導覽']]},
      ]})
  await expectPage(grades, `<title>Grades</title><table><tr><td data-label="Course name">Algebra</td><td data-label="Grade">B+</td></tr></table>`, 'grades', {
    kind:'grades', actions: [], cut:false, groups:[{name:'',keys:['Course name','Grade'],rows:[['Algebra','B+']]}]})

  // Neither private form state nor hidden screen-reader or navigation
  // duplicates should appear in record data.
  await expectPage(
    grades,
    `<nav>GPA: 9</nav><form><p>Grade: 8</p>
    <input type="hidden" name="state" value="ignored"></form>
    <table><tr><th>Grade</th><th>Course</th></tr>
      <tr><td>A<span hidden>ignored</span><input type="hidden" value="ignored">
        <span aria-hidden="true">ignored</span><button>ignored</button></td>
        <td>Applied   \u202e Physics<input value="ignored"><textarea>ignored</textarea>
          <select><option>ignored</option></select><script type="text/plain">ignored</script></td></tr>
      <tr hidden><td>ignored</td></tr>
      <tr aria-hidden="true"><td>ignored</td></tr>
      <tr style="display:none"><td>ignored</td></tr>
    </table><footer><p>GPA: 9</p>${sample}</footer>`,
    'grades',
    {
      kind: 'grades',
      actions: [],
      cut: false,
      groups: [{ name: '', keys: ['Grade', 'Course'], rows: [['A', 'Applied Physics']] }],
    },
  )
  await page.evaluate(() => document.body.replaceChildren())
  assert.equal(await inspect('grades'), null, 'No stale records after clearing the DOM')
  checks++

  for (const [url, kind] of [
    [grades, 'grades'],
    [portfolio, 'portfolio'],
  ]) {
    for (const blockedLogin of [
      '<form><input type="password"></form>',
      '<input autocomplete="one-time-code">',
      '<section class="login-section">登入</section>',
    ])
      await expectPage(url, blockedLogin + sample, kind, null)
    await expectPage(url, '<main>Loading…</main>', kind, null)
    await expectPage(url, sample, kind === 'grades' ? 'portfolio' : 'grades', null)
    await expectPage(url.replace('https:', 'http:'), sample, kind, null)
    await expectPage(url.replace('.tw/', '.tw.invalid/'), sample, kind, null)
    await expectPage(url.replace('.tw/', '.tw:8443/'), sample, kind, null)
    await expectPage(url.replace(/(graderanking|eportfolio)/, '$1-other'), sample, kind, null)
  }
  await expectPage(grades, sample, 'unknown', null)
  await expectPage(grades.replace('/graderanking/index', '/StuInfo/index'), sample, 'grades', null)
  await expectPage(grades, '<table><tr><td>Public notice</td></tr></table>', 'grades', null)
  fixtures.set(portfolio, menu)
  await load(portfolio + 'outer', '<iframe src="/eportfolio/"></iframe>')
  assert.equal(await inspect('portfolio', undefined, undefined, page.frames()[1]), null)
  checks++

  const rejectedLinks = [
    '#top',
    'javascript:void(0)',
    '../outside',
    'https://example.invalid/eportfolio/credits',
    grades,
    portfolio,
    'http://portal.aca.ntu.edu.tw/eportfolio/credits',
    '/eportfolio-other/credits',
    'logout',
    'delete',
    'update',
    'save',
    'apply',
    'print',
    'export',
    'report?ticket=ignored',
    'report?token=ignored',
    'report?session=ignored',
  ]
    .map((href, i) => `<a href="${href}">Credits ${i}</a>`)
    .join('')
  await load(
    portfolio,
    `<nav>
    <a id="section" href="courses?year=114">Student's courses</a>
    <a download href="transcript">Course download</a>
    <a href="report">申請學分</a>
    <a href="record">Delete course</a>
    <a href="entry">Edit course</a>
    ${rejectedLinks}
  </nav>`,
  )
  const section = "Student's courses"
  assert.deepEqual((await inspect('portfolio')).actions, [section])
  for (const [index, label] of [
    [-1, section],
    [1, section],
    [0, 'other'],
    [0, ''],
  ])
    assert.equal(await inspect('portfolio', index, label), false)
  await page.evaluate(() => (document.querySelector('#section').href = 'https://example.invalid/courses'))
  assert.equal(await inspect('portfolio', 0, section), false, 'Target must be rechecked at action time')
  assert.equal(page.url(), portfolio)
  checks++

  // A permitted link navigates to the approved in-memory fixture. Its click
  // handler would cancel ordinary clicks, but must never run in the reader.
  await page.evaluate(() => {
    const a = document.querySelector('#section')
    a.href = 'courses?year=114'
    a.onclick = (event) => {
      event.preventDefault()
      throw Error('Unexpected handler')
    }
  })
  const target = portfolio + 'courses?year=114'
  fixtures.set(target, '<main><div class="course-item">Ceramics</div></main>')
  await Promise.all([page.waitForURL(target, { timeout: 3000 }), inspect('portfolio', 0, section)])
  assert.deepEqual((await inspect('portfolio')).groups[0].rows, [['Ceramics']])
  checks++

  await load(
    grades,
    `<label>學期 <select id="terms">
    <option selected value="a">114-1</option><option value="b">114-2</option>
    <option value="all">全部</option><option disabled>113-1</option><option value="">113-2</option>
    </select></label>
    <select name="other"><option>1</option><option>2</option></select>
    <select name="semester" disabled><option>1</option><option>3</option></select>
    <select name="term" hidden><option>1</option><option>4</option></select>
    <select name="year" multiple><option>5</option></select>
    ${sample}`,
  )
  await page.evaluate(() => {
    window.changed = 0
    document.addEventListener('change', (e) => {
      window.changed++
      document.querySelector('td').textContent = e.target.value === 'b' ? 'B+' : 'All grades'
    })
  })
  const before = await inspect('grades')
  assert.deepEqual(before.actions, ['114-2', '全部'])
  assert.equal(await inspect('grades', 0, '114-1'), false)
  assert.equal(await page.evaluate(() => window.changed), 0)
  assert.equal(await inspect('grades', 0, '114-2'), true)
  assert.equal(await inspect('grades', 0, '114-2'), false, 'Stale semester cannot be selected twice')
  const after = await inspect('grades')
  assert.deepEqual(after.groups, [{ name: '', keys: [], rows: [['Grade', 'B+']] }])
  assert.deepEqual(after.actions, ['114-1', '全部'])
  assert.equal(await inspect('grades', 1, '全部'), true)
  assert.deepEqual((await inspect('grades')).groups[0].rows, [['Grade', 'All grades']])
  assert.equal(await page.evaluate(() => window.changed), 2)
  checks++

  // Keep the snapshot within the limits enforced by AcademicRecords.parse.
  await load(grades, '<table><tr><th>Grade</th></tr>' + '<tr><td>A</td></tr>'.repeat(381) + '</table>')
  const many = await inspect('grades')
  assert.equal(many.cut, true)
  assert.equal(many.groups[0].rows.length, 380)
  await load(
    portfolio,
    '<table>' +
      ('<tr>' + ('<td>' + 'x'.repeat(400) + '</td>').repeat(21) + '</tr>').repeat(36) +
      '</table>',
  )
  const wide = await inspect('portfolio')
  assert.equal(wide.cut, true)
  assert.ok(JSON.stringify(wide).length <= 220000)
  assert.equal(wide.groups[0].rows[0].length, 20)
  assert.equal(wide.groups[0].rows[0][0].length, 360)
  checks += 2

  await load(
    grades,
    sample +
      `<select name="semester">
    <option selected>Fall 2025</option><option>Spring 2026</option>
    <option hidden>Spring 2020</option><option style="display:none">Fall 2019</option>
    <optgroup disabled><option>Fall 2020</option></optgroup>
  </select>`,
  )
  assert.deepEqual((await inspect('grades')).actions, ['Spring 2026'])
  checks++
  await load(portfolio, '<a href="courses">Course list<span hidden>ignored</span></a>')
  assert.deepEqual((await inspect('portfolio')).actions, ['Course list'])
  checks++

  // Some semester reports offer a term picker before the first result table.
  await expectPage(grades,
    '<select name="semester"><option value="">Select</option><option>114-2</option></select>',
    'grades', {kind:'grades',actions:['114-2'],groups:[],cut:false})
  assert.deepEqual(errors, [])
  assert.equal(fixtures.size, 0)
  assert.equal(blocked, 0)
  console.log(`Passed ${checks} offline academic reader checks with no external requests.`)
} finally {
  await browser.close()
}
