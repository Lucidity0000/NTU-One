// Called on the verified top-level Webmail page. Read only the authenticated folder controls,
// list rows or requested message. The app follows only exact, already rendered links.
// prettier-ignore
request => {
  'use strict'
  const student = request.provider === 0
  const origin = 'https://wmail1.cc.ntu.edu.tw'
  const context = new URL(location.href)
  if (
    !isSecureContext ||
    window !== top ||
    location.origin !== origin ||
    context.username ||
    context.password ||
    ![0, 1].includes(request.provider) ||
    !(student ? /^\/rc\/(?:index\.php)?$/ : /^\/imp\/(?:mailbox|index|message|login)\.php$/).test(
      context.pathname,
    )
  )
    return { status: 'unsupported' }
  if (
    document.querySelector(
      'input[type=password],form#login-form,form#imp_login,[autocomplete=one-time-code],[id*=captcha i]',
    )
  ) {
    // A login hint is enough to stop a detached read. Only a sign-in document
    // can be offered to the user. Never reveal a message containing form fields.
    if (request.signIn) {
      const login = student
        ? (!context.search || context.search === '?_task=login') &&
          (!window.rcmail?.env?.task || window.rcmail.env.task === 'login') &&
          document.querySelector('form#login-form')
        : /^\/imp\/(?:login|index)\.php$/.test(context.pathname) &&
          document.querySelector('form#imp_login')
      if (
        !login ||
        document.querySelector(
          '#mailboxlist,#messagelist,#messagebody,#messagecontent,#messageBody,.message-part,#folderTree',
        )
      )
        return { status: 'unsupported' }
    }
    return { status: 'login' }
  }
  const wait = { status: 'wait' }
  const norm = (s, max) =>
    String(s || '')
      .replace(/[\p{Cc}\p{Cf}]+/gu, ' ')
      .replace(/\s+/g, ' ')
      .trim()
      .slice(0, max)
  const plain = (el, max) => norm(el?.textContent, max)
  const env = student ? window.rcmail?.env : null
  if (student && (!env || env.task !== 'mail')) return wait
  if (
    student &&
    ((context.searchParams.has('_task') && context.searchParams.get('_task') !== 'mail') ||
      context.searchParams.getAll('_action').length > 1 ||
      !['', 'list', 'show'].includes(context.searchParams.get('_action') || ''))
  )
    return { status: 'unsupported' }
  const account = (value) => {
    if(typeof value !== 'string' || value.length>120 || /\p{Cf}/u.test(value))return ''
    const s = value.trim().toLowerCase()
    const m = s.match(/^([a-z0-9][a-z0-9_.-]{0,63})(?:@(?:(msa|ccms)\.)?ntu\.edu\.tw)?$/)
    if(m?.[2] && m[2] !== (student ? 'msa' : 'ccms')) return ''
    return m?.[1] || ''
  }
  // The message pane never supplies the logged-in identity or a folder URL.
  const owners = new Set([account(env?.username)])
  for (const label of document.querySelectorAll(
    student
      ? '#taskmenu .username, #header .username, #layout-menu .username, #layout-sidebar .username, #mailboxlist-container .username, .header .username'
      : '#horde-user, #horde-sidebar .username, #horde-menu .username, #horde-userinfo .username',
  )) {
    if (!label.closest('#messagebody,#messagecontent,#messagelist,#messageBody,.message-part')) {
      owners.add(account(label.textContent))
      if (label.title.includes('@')) owners.add(account(label.title))
    }
  }
  owners.delete('')
  if (owners.size !== 1) return { status: 'identity' }
  const owner = [...owners][0]
  if (request.identify) return { status: 'verified', owner }
  const safe = (value) =>
    typeof value === 'string' &&
    value.length > 0 &&
    value.length <= 220 &&
    value === value.trim() &&
    !/[\p{Cc}\p{Cf}]/u.test(value)
  const uid = (value) => /^[1-9][0-9]{0,15}$/.test(value || '')
  const mailbox = (link) =>
    student
      ? link.searchParams.get('_mbox')
      : link.searchParams.get('mailbox') || link.searchParams.get('mbox')
  const message = (link) => link.searchParams.get(student ? '_uid' : 'index')
  const valid = (link, reading) => {
    if (link.origin !== origin || link.username || link.password || link.hash) return false
    const q = link.searchParams
    const keys = [...q.keys()]
    if (new Set(keys).size !== keys.length || !safe(mailbox(link))) return false
    if (student) {
      if (
        !/^\/rc\/(?:index\.php)?$/.test(link.pathname) ||
        q.get('_task') !== 'mail' ||
        keys.some((k) => !['_task', '_mbox', '_action', '_uid'].includes(k))
      )
        return false
      return reading
        ? q.get('_action') === 'show' && uid(message(link))
        : !q.has('_uid') && (!q.has('_action') || q.get('_action') === 'list')
    }
    if (
      q.has('mailbox') === q.has('mbox') ||
      keys.some((k) => !['mailbox', 'mbox', 'page', 'index'].includes(k)) ||
      (q.has('page') && !/^[1-9][0-9]{0,6}$/.test(q.get('page')))
    )
      return false
    return reading
      ? link.pathname === '/imp/message.php' && uid(message(link))
      : /^\/imp\/(?:mailbox|index)\.php$/.test(link.pathname) && !q.has('index')
  }
  const target = (el, reading) => {
    if (!el?.getAttribute('href') || el.hasAttribute('download') || el.closest('[aria-disabled=true]') ||
        (el.target && el.target !== '_self'))
      return
    try {
      const link = new URL(el.href)
      if (valid(link, reading)) return link
    } catch {}
  }

  if (
    request.uid &&
    valid(context, true) &&
    message(context) === request.uid &&
    mailbox(context) === request.folder
  ) {
    const pane = document.querySelector(
      student ? '#messagebody' : '#messageBody,#message-body,.messageBody',
    )
    if (!pane) return wait
    const body = (pane.innerText || '')
      .slice(0, 45000)
      .replace(/(?![\n\t])[\p{Cc}\p{Cf}]/gu, '')
      .trim()
    // Capture visible captions and absolute destinations without resolving relative
    // addresses against an authenticated page or contacting any link target.
    const links = []
    const destinations = new Set()
    let remaining = 12000
    const visible = (el) =>
      el.getClientRects().length && getComputedStyle(el).visibility === 'visible' &&
      !el.closest('[hidden],[aria-hidden=true],[aria-disabled=true]')
    for (const anchor of pane.querySelectorAll('a[href]')) {
      if (links.length >= 24 || !remaining) break
      const href = anchor.getAttribute('href').trim()
      if (!visible(anchor) || href.length > Math.min(remaining, 2048) ||
          !/^(?:https?:\/\/|mailto:)/i.test(href) || /[\p{Cc}\p{Cf}\s\\]/u.test(href)) continue
      try {
        const link = new URL(href)
        if (link.username || link.password || link.hostname === context.hostname ||
            destinations.has(link.href) || link.href.length > Math.min(remaining, 2048)) continue
        destinations.add(link.href)
        remaining -= link.href.length
        links.push({ url: link.href, label: norm(anchor.innerText, 100) })
      } catch {}
    }
    // Only official attachment controls outside the sender's content can identify a
    // MIME part. Keep authenticated download URLs in the campus process and return
    // one only on an explicit request for this exact folder, message and part.
    const files = []
    let download = ''
    const selector = student
      ? '#attachment-list a[href],#attachmentlist a[href],#message-attachments a[href]'
      : '#attachmentList a[href],#attachments a[href],#messageAttachments a[href]'
    for (const anchor of document.querySelectorAll(selector)) {
      if (files.length >= 24) break
      if (!visible(anchor) ||
          anchor.closest('#messagebody,#messageBody,#message-body,.messageBody,.message-part')) continue
      let url
      try { url = new URL(anchor.href) } catch { continue }
      if (url.origin !== origin || url.username || url.password || url.hash || url.href.length > 2400 ||
          mailbox(url) !== request.folder || message(url) !== request.uid) continue
      const q = url.searchParams
      const keys = [...q.keys()]
      if (new Set(keys).size !== keys.length) continue
      const part = q.get(student ? '_part' : 'id')
      if (!part || part.length > 48 || !/^[1-9][0-9]{0,6}(?:\.[1-9][0-9]{0,6}){0,7}$/.test(part)) continue
      if (student) {
        if (!/^\/rc\/(?:index\.php)?$/.test(url.pathname) || q.get('_task') !== 'mail' ||
            q.get('_action') !== 'get' || keys.some(k => !['_task','_mbox','_uid','_part','_action','_download','_token'].includes(k)) ||
            (q.has('_download') && q.get('_download') !== '1') ||
            (q.has('_token') && !/^[a-zA-Z0-9._~-]{1,256}$/.test(q.get('_token')))) continue
      } else {
        if (url.pathname !== '/imp/view.php' || q.get('actionID') !== 'download_attach' ||
            q.has('mailbox') === q.has('mbox') ||
            keys.some(k => !['actionID','mailbox','mbox','index','id'].includes(k))) continue
      }
      // Roundcube's filename link also contains a separate size span. Including
      // "(31 KB)" in the name breaks extension-based previews and saved filenames.
      const filename = anchor.querySelector('.attachment-name')?.innerText
      const full = filename && /…|\.\.\./.test(filename) && anchor.title
      const name = norm(anchor.getAttribute('download') || full || filename || anchor.innerText || anchor.title, 140)
        .replace(/[\uD800-\uDBFF]$/, '')
      if (!name || files.some(file => file.part === part)) continue
      files.push({ part, name })
      if (part === request.part) download = url.href
    }
    return { status: 'message', owner, folder: request.folder, uid: request.uid, body, links, files, download }
  }

  const names = {
    inbox: ['inbox', '收件匣', '收件箱'],
    drafts: ['drafts', 'draft', '草稿', '草稿匣', '草稿箱'],
    sent: [
      'sent',
      'sent mail',
      'sent items',
      'sent-mail',
      '寄件備份',
      '寄件匣',
      '已傳送',
      '已寄出',
      '已寄件',
    ],
    junk: ['junk', 'junk mail', 'spam', 'junk e-mail', '垃圾郵件', '廣告信', '垃圾信件', '垃圾信'],
    trash: ['trash', 'deleted items', 'deleted messages', '刪除的郵件', '垃圾桶', '已刪除', '資源回收桶'],
  }
  const links = new Map()
  const folders = []
  let current = env?.mailbox || mailbox(context) || ''
  const selector = student
    ? '#mailboxlist a[href]'
    : '#folderTree a[href],#horde-sidebar a[href],#imp-sidebar a[href],#folderlist a[href]'
  let partial = false
  for (const el of document.querySelectorAll(selector)) {
    if (el.closest('#messagebody,#messageBody,#messagecontent,.message-part')) continue
    const link = target(el, false)
    if (!link) {
      if(el.closest('li.mailbox'))partial=true
      continue
    }
    const id = mailbox(link)
    if (links.has(id)) continue
    if (folders.length >= 48) {
      partial = true
      break
    }
    const item = el.closest('li')
    const name = plain(el, 100).replace(/\s*\([0-9]+\)\s*$/, '') || norm(id, 100)
    const normalized = [id.replace(/^inbox[./]/i, ''), name].map((s) => s.trim().toLowerCase())
    const kinds = Object.keys(names).filter(
      (k) =>
        item?.classList.contains(k) ||
        env?.[k + '_mailbox'] === id ||
        normalized.some((n) => names[k].includes(n)),
    )
    const kind = kinds.length === 1 ? kinds[0] : ''
    folders.push({ id, name, kind })
    links.set(id, link.href)
    if (!current && item?.classList.contains('selected')) current = id
  }
  if (!folders.length) return wait
  if (request.folder && !links.has(request.folder)) return { status: 'missing', owner }
  if (request.folder && request.folder === mailbox(context) && request.folder !== current) return wait
  if (request.folder && request.folder !== current)
    return { status: 'navigate', owner, next: links.get(request.folder) }
  if (!links.has(current)) return wait
  const listing = document.querySelector(
    student ? '#messagelist' : '#messages,#messageList,#mailbox,#msglist',
  )
  if (
    !listing ||
    listing.closest('#messagebody,#messageBody,.message-part') ||
    (student && window.rcmail.busy === true)
  )
    return wait
  const rows = []
  const seen = new Set()
  // Only use excerpts already present in the list. Following an unread link can
  // change server state, so it remains exclusive to an explicit open request.
  const excerpts = '.snippet,.preview,.message-preview,.message-snippet,.msgPreview,.msgSnippet'
  let found = 0
  for (const row of listing.querySelectorAll('tr')) {
    const subject =
      row.querySelector('td.subject .subject') || row.querySelector('td.subject,td.msgSubject,.msgSubject')
    if (!subject) continue
    found++
    let id = ''
    const anchors = subject.matches('a[href]') ? [subject] : subject.querySelectorAll('a[href]')
    for (const anchor of anchors) {
      if (anchor.closest(excerpts)) continue
      const link = target(anchor, true)
      if (!link || mailbox(link) !== current) continue
      id = message(link)
      if (request.uid && request.uid === id) return { status: 'navigate', owner, next: link.href }
      break
    }
    if (id && seen.has(id)) continue
    if (id) seen.add(id)
    if (rows.length >= 48) break
    const from = row.querySelector('.fromto,.from,.to,.sender,.msgFrom,.msgTo')
    const date = row.querySelector('.date,.msgDate')
    const excerpt = row.querySelector(excerpts)
    const preview = excerpt?.getClientRects().length
      ? norm(excerpt.innerText, 160).replace(/[\uD800-\uDBFF]$/, '')
      : ''
    let title = subject
    if (subject.querySelector(excerpts)) {
      title = subject.cloneNode(true)
      title.querySelectorAll(excerpts).forEach((node) => node.remove())
    }
    rows.push({
      id,
      subject: plain(title, 200),
      preview,
      from: plain(from, 125),
      date: plain(date, 44),
      unread: row.classList.contains('unread'),
    })
  }
  const count = Number(env?.messagecount)
  const empty = !rows.length &&
    !!listing.querySelector('.empty,.nomessages,.emptyMailbox')
  if (!rows.length && !(student && count === 0) && !empty && !document.querySelector('.emptyMailbox'))
    return wait
  if (request.uid) return { status: 'missing', owner }
  return {
    status: 'folder',
    owner,
    current,
    folders,
    rows,
    empty,
    partial,
    more: found > rows.length || count > rows.length,
  }
}
