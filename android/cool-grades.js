// Read only student-visible grade cells. Rebuild an allowlisted table for the native parser.
// This reader never returns the document, attributes from controls, or scripts.
// prettier-ignore
(cid, account) => {
  'use strict'
  const digit = (v) => typeof v === 'string' && /^[1-9][0-9]{0,15}$/.test(v)
  if (!digit(cid) || !digit(account) || !isSecureContext || window !== top) return null
  const base = 'https://cool.ntu.edu.tw/courses/' + cid + '/grades'
  if (
    ![base, base + '/', base + '/' + account, base + '/' + account + '/'].includes(location.href) ||
    document.querySelector(
      'input[type=password],#login_form,[autocomplete=one-time-code],iframe[src*=captcha i]',
    )
  )
    return null
  const tables = document.querySelectorAll('#grades_summary')
  if (tables.length !== 1) return null
  const table = tables[0]
  const ignore =
    'script,style,template,noscript,textarea,select,iframe,svg,input,[hidden],[inert],[aria-hidden=true],' +
    '.hidden,.hide,.d-none,.screenreader-only,.screenreader_only,.sr-only,.tooltip_text,.tooltip_wrap,' +
    '.original_score,.grade-details,.comments,.context,[contenteditable=true]'
  const visibility = new WeakMap()
  function visible(el) {
    if (!el) return false
    if (visibility.has(el)) return visibility.get(el)
    const css = getComputedStyle(el)
    const rect = el.getBoundingClientRect()
    const ok =
      !el.matches(ignore) &&
      css.display !== 'none' &&
      css.visibility === 'visible' &&
      css.contentVisibility !== 'hidden' &&
      Number(css.opacity) > 0 &&
      (css.display === 'contents' ||
        (rect.width > 0 && rect.height > 0 && el.getClientRects().length > 0)) &&
      (!el.parentElement || visible(el.parentElement))
    visibility.set(el, ok)
    return ok
  }
  if (!visible(table)) return null
  const text = (el) => {
    if (!visible(el)) return ''
    const walk = document.createTreeWalker(el, NodeFilter.SHOW_TEXT)
    let s = ''
    for (let i = 0; i < 100 && s.length < 1024 && walk.nextNode(); i++)
      if (visible(walk.currentNode.parentElement)) s += ' ' + walk.currentNode.nodeValue.slice(0, 1024)
    return s.replace(/[\s\u0000-\u001f\u202a-\u202e\u2066-\u2069]+/g, ' ').trim()
  }
  const escape = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
  function matches(el) {
    return (
      (!el.hasAttribute('data-user-id') || el.dataset.userId === account) &&
      (!el.hasAttribute('data-student-id') || el.dataset.studentId === account) &&
      (!el.hasAttribute('data-course-id') || el.dataset.courseId === cid)
    )
  }
  const held =
    '.muted,.excused,.unposted,.hidden_grade,.grade_hidden,.what_if,.what-if,.changed,.icon-muted,' +
    '.icon-off,[data-muted=true],[data-posted=false],[data-excused=true],[data-grade-hidden=true],[data-unposted=true]'
  const whatIf = '.student_entered_score,.student-entered-score,.what_if_score,.what-if-score'
  const number = /^[0-9]{1,7}(?:\.[0-9]{1,8})?$/
  const clean = (s) =>
    s
      .replace(/／/g, '/')
      .replace(/\bout\s+of\b/i, '/')
      .trim()
  const first = (el, selector) => Array.from(el.querySelectorAll(selector)).find(visible)
  function score(row) {
    const cell = first(row, 'td.assignment_score,td.score,td.grade')
    if (!cell) return ''
    const holder = first(cell, '.score_holder,.score-holder')
    const inline = first(cell, '.points_possible,.points-possible,.possible')
    const separate = first(row, 'td.points_possible,td.points-possible,td.assignment_points_possible')
    let possible = clean(text(inline || separate)).replace(/^\/\s*/, '')
    let earned = clean(text(first(cell, '.grade,.score_value,.grade_value')))
    const full = clean(text(cell))
    const parts = clean(text(holder) || full).split('/')
    if (parts.length === 2 && number.test(parts[0].trim())) earned = parts[0].trim()
    if (!earned && !inline && parts.length === 1) earned = parts[0]
    if (!possible && parts.length === 2) possible = parts[1].trim()
    if (!possible && full.split('/').length === 2) possible = full.split('/')[1].trim()
    return (
      (number.test(earned) ? '<span class="grade">' + earned + '</span>' : '') +
      (number.test(possible) ? '<span class="points_possible"> / ' + possible + '</span>' : '')
    )
  }
  const end = '</table>'
  let html = '<table id="grades_summary">',
    count = 0,
    scanned = 0
  rows: for (const row of table.querySelectorAll(
    'tr.student_assignment,tr[id^=submission_],tr[data-assignment-id]',
  )) {
    if (++scanned > 1500 || count >= 500) break
    if (
      !visible(row) ||
      row.closest(held) ||
      row.querySelector(held) ||
      Array.from(row.querySelectorAll(whatIf)).some((el) => text(el))
    )
      continue
    for (let parent = row; parent; parent = parent.parentElement) if (!matches(parent)) continue rows
    for (const el of row.querySelectorAll('[data-course-id],[data-user-id],[data-student-id]'))
      if (!matches(el)) continue rows
    const title = first(row, 'th.title,td.title,.assignment_name,th[scope=row]') || first(row, 'th')
    if (!title) continue
    const link = title.matches('a[href]') ? title : title.querySelector('a[href]')
    const name = escape(text(link || title).slice(0, 400))
    if (!name) continue
    let id = row.getAttribute('data-assignment-id') || ''
    for (const c of row.classList) {
      const m = c.match(/^assignment[_-]([1-9][0-9]{0,15})$/)
      if (!m) continue
      if (id && id !== m[1]) continue rows
      id = m[1]
    }
    if (id && !digit(id)) continue
    const hint = row.id.match(/^submission_([1-9][0-9]{0,15})$/)
    let label = name
    if (link) {
      let u
      try {
        u = new URL(link.href)
      } catch {
        continue
      }
      const p = u.pathname.match(
        /^\/courses\/([0-9]+)\/(assignments|quizzes|discussion_topics)\/([1-9][0-9]{0,15})(?:\/submissions\/([0-9]+))?\/?$/,
      )
      if (
        u.origin !== location.origin ||
        u.username ||
        u.password ||
        !p ||
        p[1] !== cid ||
        (u.search && !/^\?module_item_id=[0-9]+$/.test(u.search)) ||
        (p[4] && (p[2] !== 'assignments' || p[4] !== account)) ||
        (p[2] === 'assignments' && id && p[3] !== id)
      )
        continue
      label = '<a href="' + u.pathname + '">' + name + '</a>'
    } else if (!id && !hint) continue
    const group = row.dataset.groupId || row.dataset.assignmentGroupId
    const line =
      '<tr class="student_assignment"' +
      (id ? ' data-assignment-id="' + id + '"' : '') +
      (hint ? ' id="' + hint[0] + '"' : '') +
      (digit(group) ? ' data-group-id="' + group + '"' : '') +
      (row.closest('[data-course-id]') ? ' data-course-id="' + cid + '"' : '') +
      (row.closest('[data-user-id],[data-student-id]') ? ' data-student-id="' + account + '"' : '') +
      '><th class="title">' +
      label +
      '</th><td class="assignment_score">' +
      score(row) +
      '</td></tr>'
    if (html.length + line.length + end.length > 300000) break
    html += line
    count++
  }
  return count ? html + end : null
}
