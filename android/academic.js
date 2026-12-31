// Runs only on the selected Office of Academic Affairs page. No network, storage,
// injected interface or form submission. Data stays in the foreground activity.
(kind, action, expected) => {
  'use strict'
  const portfolio = kind === 'portfolio'
  const root = portfolio ? 'https://portal.aca.ntu.edu.tw' : 'https://if190.aca.ntu.edu.tw'
  const path = portfolio ? /^\/eportfolio(?:\/|$)/i : /^\/graderanking(?:\/|$)/i
  if ((!portfolio && kind !== 'grades') || location.origin !== root || !path.test(location.pathname) ||
      window !== window.top || !window.isSecureContext || !document.body ||
      document.querySelector('input[type=password],.login-section,[autocomplete=one-time-code],iframe[src*=captcha i]')) return null
  const compact = (s, limit = 160) => String(s || '').replace(/[\u0000-\u001f\u202a-\u202e\u2066-\u2069\s]+/g, ' ').trim().slice(0,limit)
  const visible = el => el && !el.closest('script,style,template,noscript,[hidden],[aria-hidden=true],footer') &&
    el.getClientRects().length && getComputedStyle(el).visibility === 'visible'
  const read = (el, n) => {
    if (!visible(el)) return ''
    if (!el.querySelector('input,button,textarea,select,script,style,[hidden],[aria-hidden=true]')) return compact(el.innerText,n)
    const parts = []
    const walk = document.createTreeWalker(el,NodeFilter.SHOW_TEXT)
    while (walk.nextNode() && parts.length < 60) {
      const parent = walk.currentNode.parentElement
      if (visible(parent) && !parent.closest('input,button,textarea,select')) parts.push(walk.currentNode.nodeValue)
    }
    return compact(parts.join(' '),n)
  }
  const groups = [], actions = [], taken = new Set(), commands = []
  let count = 0, cut = false
  const add = (name, keys, rows) => {
    if (!rows.length) return
    if (groups.length >= 40 || count >= 380) {cut = true; return}
    const rest = 380-count
    if (rows.length > rest) cut = true
    const items = rows.slice(0,rest)
    count += items.length
    groups.push({name,keys,rows:items})
  }
  const addAction = (text, run) => {
    if (!text || taken.has(text) || actions.length >= 80) return
    taken.add(text)
    actions.push(text)
    commands.push(run)
  }
  const relevant = portfolio ? /學習|學分|課程|修課|導師|學籍|歷程|活動|競賽|服務學習|社團|基本資料|學術|畢業|credit|advisor|course|learning|activit|club|competition|achievement|basic info|graduation/i :
    /成績|學年|學期|學分|名次|排名|歷年|歷學|grade|rank|semester|term|transcript|gpa/i
  // Only local, read-only section links. Never execute a site's onclick handler.
  for (const a of document.querySelectorAll('a[href]')) {
    if (a.hasAttribute('download') || !a.getAttribute('href') || a.getAttribute('href').startsWith('#')) continue
    let dest
    try { dest = new URL(a.href) } catch { continue }
    if (dest.origin !== root || dest.username || dest.password || !path.test(dest.pathname) ||
        !/^[a-zA-Z0-9_./-]+$/.test(dest.pathname) || dest.href === location.href ||
        /login|logout|delete|remove|save|enroll|withdraw|insert|update|cancel|apply|register|submit|(?<!cr)edit|print|export|download|survey|token|ticket|password|session/i.test(dest.href)) continue
    const item = a.matches('[data-i18n]') ? a : a.querySelector('[data-i18n]')
    const known = portfolio && /^menu-[123]-[1-4]$/.test(item?.getAttribute('data-i18n') || '')
    const title = visible(a) ? read(a,72) : (known && !a.querySelector('[hidden],[aria-hidden=true]') ? compact(a.textContent,72) : '')
    if (!known && (!visible(a) || !relevant.test(title))) continue
    if (/刪除|修改|編輯|送出|下載|申請|列印|取消|報名|登出|登入|問卷|\b(?:delete|remove|edit|cancel|submit|save|withdraw|sign out|log out|apply|download|print|register|survey)\b/i.test(title)) continue
    addAction(title, () => { location.assign(dest.href); return true })
  }
  // Let the university's read-only term selector refresh the results on a student tap.
  for (const select of document.querySelectorAll('select')) {
    if (!visible(select) || select.disabled || select.multiple || select.closest('[contenteditable]') ||
        !/semester|term|year|學期|學年|^sem$|^yr$/i.test([select.name,select.id,select.getAttribute('aria-label'),select.labels?.[0]?.innerText].join(' '))) continue
    for (const option of select.options) {
      const text = compact(option.textContent,60)
      if (!option.value || option.matches(':disabled') || option.closest('[hidden],[aria-hidden=true]') ||
          getComputedStyle(option).display==='none' || option.selected || !/\d|全部|全學|all/i.test(text)) continue
      addAction(text, () => {
        select.selectedIndex = option.index
        select.dispatchEvent(new Event('change',{bubbles:true}))
        return true
      })
    }
  }
  if (Number.isInteger(action)) {
    if (action < 0 || !expected || actions[action] !== expected) return false
    return commands[action]()
  }
  const heading = el => {
    const caption = read(el.querySelector('caption'))
    if (caption) return caption
    for (let node=el,depth=0;node && depth<4;depth++,node=node.parentElement) {
      let prev = node.previousElementSibling
      for (let i=0;prev && i<3;i++,prev=prev.previousElementSibling) {
        if (prev.matches('table')) break
        const selector = 'h1,h2,h3,h4,h5,h6,legend,.card-header,[class*=title i],strong'
        const text = read(prev.matches(selector) ? prev : prev.querySelector(selector),80)
        if (text) return text
      }
    }
    return ''
  }
  const facts = [], seen = new Set()
  const fact = (k, v) => {
    if (!k || !v || k === v || seen.has(k+'\n'+v) || facts.length>=60) return
    seen.add(k+'\n'+v); facts.push([k,v])
  }
  for (const el of document.querySelectorAll('dt,[data-i18n],.label,.info-label,.field-label,.stat-label,.item-title,label')) {
    if (el.closest('table,form,nav,header,aside,a,button') || el.querySelector('input,textarea,select') || !visible(el)) continue
    const k = read(el,75)
    if (!k || (!relevant.test(k) && !/^(basic-info|teacher-info|graduate|learning-footprint)-/.test(el.dataset.i18n || '') &&
        !el.matches('dt') && !/平均|總計|科系|學系|院系|系所|年級|類別|狀態|average|department|status/i.test(k))) continue
    const value = el.nextElementSibling || (el.parentElement.children.length===1 && el.parentElement.nextElementSibling)
    if (value && !value.matches('dt,label,table,form,a,button,input,textarea,select') && !value.querySelector('table,input,select,button,textarea') && value.innerText?.length < 350)
      fact(k,read(value,350))
  }
  for (const el of document.querySelectorAll('p,li,.summary,.stat,span,strong')) {
    if (!visible(el) || el.closest('nav,aside,header,form,table,a,button') || el.children.length>3) continue
    const text = read(el,120)
    const m = text.match(/^([^:：]{1,42})[:：]\s*(.{1,72})$/)
    if (m && relevant.test(m[1]) && /[\dA-F]/.test(m[2])) fact(m[1],m[2])
  }
  if (facts.length) add('',[],facts)
  for (const table of document.querySelectorAll('table,[role=grid],[role=table]')) {
    if (!visible(table) || table.closest('nav,header,footer') || table.querySelector('table,[role=grid]')) continue
    const rows = [], name = heading(table)
    let keys = []
    for (const tr of table.querySelectorAll('tr,[role=row]')) {
      if (!visible(tr)) continue
      if (rows.length>=380) {cut=true;break}
      const cells = Array.from(tr.querySelectorAll('td,th,[role=cell],[role=gridcell],[role=columnheader]')).filter(visible)
      if (cells.length > 20) cut = true
      const values = cells.slice(0,20).map(c => read(c,360))
      if (!values.some(Boolean)) continue
      const allHead = cells.every(c => c.matches('th,[role=columnheader]'))
      if (allHead || tr.closest('thead') || (!rows.length && !keys.length && values.length>1 &&
          /課程名稱|科目名稱|course (title|name)|學年度|學期別|科目代號|activity name/i.test(values.join(' ')) &&
          !values.some(x=>/^\d/.test(x)))) {
        keys = values
      } else if (cells.length>=2 && cells[0].matches('th') && cells[1].matches('td') && !keys.length && cells.length%2===0 &&
                 cells.every((c,i)=>i%2 || c.matches('th'))) {
        for (let i=0;i<values.length;i+=2) rows.push(values.slice(i,i+2))
      } else rows.push(values)
    }
    if (portfolio || relevant.test([name,...keys,...rows.slice(0,6).flat()].join(' ')) || relevant.test(document.title))
      add(name,keys,rows)
  }
  // Card layouts on narrow screens may have no HTML table.
  for (const area of document.querySelectorAll('main,article,section,.content,[role=main]')) {
    if (!visible(area) || area.querySelector('table') || area.closest('nav,header,footer')) continue
    const rows = []
    for (const el of area.querySelectorAll('.card-body,.record,.list-group-item,.activity-item,.course-item,li')) {
      if (!visible(el) || el.closest('form,nav,aside,header,footer') || el.querySelector('a,input,button,li')) continue
      const text = read(el,360)
      if (!text || seen.has(text) || (!relevant.test(text) && !portfolio)) continue
      seen.add(text)
      rows.push([text])
    }
    add(read(area.querySelector('h1,h2,h3,h4,.title')),[],rows)
  }
  const out = {kind,groups,actions,cut}
  if (!count && (!portfolio || !actions.length)) return null
  while (JSON.stringify(out).length>220000 && groups.length) {
    const last=groups[groups.length-1]
    if (last.rows.length>2) last.rows.length=Math.floor(last.rows.length/2)
    else groups.pop()
    out.cut=true
  }
  return out
}
