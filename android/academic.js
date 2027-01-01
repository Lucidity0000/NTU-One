// Runs only on the selected Office of Academic Affairs page. No network, storage,
// injected interface or form submission. Data stays in the foreground activity.
(kind, action, expected) => {
  'use strict'
  const portfolio = kind === 'portfolio'
  const root = portfolio ? 'https://portal.aca.ntu.edu.tw' : 'https://if190.aca.ntu.edu.tw'
  const path = portfolio ? /^\/eportfolio(?:\/|$)/i : /^\/graderanking(?:\/|$)/i
  if ((!portfolio && kind !== 'grades') || location.origin !== root || !path.test(location.pathname) ||
      window !== window.top || !window.isSecureContext || !document.body ||
      document.querySelector('input[type=password],.login-section,#login-form,[autocomplete=one-time-code],iframe[src*=captcha i]')) return null
  const compact = (s, limit = 160) => String(s || '').replace(/[\u0000-\u001f\u202a-\u202e\u2066-\u2069\s]+/g, ' ').trim().slice(0,limit)
  const visible = el => el && !el.closest('script,style,template,noscript,[hidden],[aria-hidden=true],footer,.modal,.overlay,[role=dialog],.visually-hidden,.sr-only') &&
    el.getClientRects().length && getComputedStyle(el).visibility === 'visible'
  const read = (el, n) => {
    if (!visible(el)) return ''
    if (!el.querySelector('input,button,textarea,select,script,style,[hidden],[aria-hidden=true],.sr-only,.visually-hidden,.modal,.overlay')) return compact(el.innerText,n)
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
  const relevant = portfolio ? /經歷|成果|足跡|服務|教師|學習|學分|課程|修課|導師|學籍|歷程|活動|競賽|服務學習|社團|基本資料|學術|畢業|credit|advisor|course|learning|activit|club|competition|achievement|basic info|graduation/i :
    /成績|學年|學期|學分|名次|排名|歷年|歷學|grade|rank|semester|term|transcript|gpa/i
  // Only local, read-only section links. Never execute a site's onclick handler.
  for (const a of document.querySelectorAll('a[href]')) {
    if (a.hasAttribute('download') || !a.getAttribute('href') || a.getAttribute('href').startsWith('#')) continue
    let dest
    try { dest = new URL(a.href) } catch { continue }
    if (dest.origin !== root || dest.username || dest.password || !path.test(dest.pathname) ||
        !/^[a-zA-Z0-9_./-]+$/.test(dest.pathname) || dest.href === location.href || dest.hash || /[?&](?:action|do|cmd)=|\.(?:xlsx?|pdf|docx?|csv|zip)$/i.test(dest.href) ||
        /login|logout|delete|remove|save|enroll|withdraw|insert|update|cancel|apply|register|submit|(?<!cr)edit|print|export|download|survey|token|ticket|password|session/i.test(dest.href)) continue
    const item = a.matches('[data-i18n]') ? a : a.querySelector('[data-i18n]')
    const known = portfolio && /^menu-(?:[123]-[1-4]|4-1)$/.test(item?.getAttribute('data-i18n') || '')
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
        if (prev.matches(items+',li,.card-body')) continue
        const selector = 'h1,h2,h3,h4,h5,h6,legend,.card-header,[class*=title i],strong'
        const text = read(prev.matches(selector) ? prev : prev.querySelector(selector),80)
        if (text) return text
      }
    }
    return ''
  }
  const facts = [], seen = new Set(), captured = new Set()
  const items = '.activity-item,.course-item,.timeline-item,.record,.list-group-item,.portfolio-item,[role=listitem]'
  const exclude = 'nav,aside,header,footer,form,[role=navigation],.sidebar,.menu,.pagination,.breadcrumb'
  const labels = 'dt,[data-i18n],.label,.info-label,.field-label,.stat-label,.item-title,label'
  const fact = (k, v) => {
    if (!k || !v || k === v || seen.has(k+'\n'+v) || facts.length>=60) return
    seen.add(k+'\n'+v); facts.push([k,v])
  }
  for (const el of document.querySelectorAll(labels)) {
    if (!visible(el) || el.closest(exclude+',table,[role=grid],[role=table],a,button,[data-i18n^=menu-]') ||
        el.querySelector('input,textarea,select') || (portfolio && el.closest(items))) continue
    const k = read(el,76).replace(/[：:]$/, '').trim()
    if (!k || (!relevant.test(k) && !/^(basic-info|teacher-info|graduate|learning-footprint|club|competition|academic-achievement|service|course-overview)-/.test(el.dataset.i18n || '') &&
        !el.matches('dt') && !/平均|總計|科系|學系|院系|系所|年級|類別|狀態|average|department|status/i.test(k))) continue
    const parent = el.parentElement
    let value = el.nextElementSibling, text = ''
    if(!value && parent?.children.length===1){
      text=compact(Array.from(parent.childNodes).filter(n=>n.nodeType===3).map(n=>n.textContent).join(' '),351).replace(/^[：:]\s*/,'')
      if (!text && !parent.matches('p,li,dt,dd,h1,h2,h3,h4,h5,section,article,main,'+items)) value=parent.nextElementSibling
    }
    if(value && !value.matches('form,table,button,input,textarea,select,nav,aside,header,section,article,ul,ol,'+labels+','+items)
      && !value.querySelector('table,form,dt,label,li,[data-i18n],.field-label,.info-label')) text=read(value,351)
    if(text && text.length<=350 && text!==k) {
      fact(k,text)
      const card=el.closest('.card-body,li')
      if(card) captured.add(card)
    }
  }
  for (const el of document.querySelectorAll('p,li,.summary,.stat,span,strong')) {
    if (!visible(el) || el.closest(exclude+',table,a,button,[role=grid],[role=table]') || (portfolio && el.closest(items)) || el.children.length>3) continue
    const text = read(el,120)
    const m = text.match(/^([^:：]{1,42})[:：]\s*(.{1,72})$/)
    if (m && relevant.test(m[1]) && (portfolio || /[\dA-F]/.test(m[2]))) fact(m[1],m[2])
  }
  if (facts.length) add('',[],facts)
  for (const table of document.querySelectorAll('table,[role=grid],[role=table]')) {
    if (!visible(table) || table.closest('nav,header,footer') || table.querySelector('table,[role=grid]')) continue
    const name = heading(table), carry = []
    let keys = [], rows = []
    for (const tr of table.querySelectorAll('tr,[role=row]')) {
      if (!visible(tr)) continue
      if (rows.length>=380) {cut=true;break}
      const cells = Array.from(tr.querySelectorAll('td,th,[role=cell],[role=gridcell],[role=columnheader],[role=rowheader]')).filter(visible)
      if (cells.length > 20) cut = true
      const values=[]
      const carried=()=>{
        while(values.length<20 && carry[values.length]?.left>0){
          const old=carry[values.length]
          old.left--
          values.push(old.text)
        }
      }
      for(const c of cells.slice(0,20)){
        carried()
        const text=read(c,361)
        if(text.length>360) cut=true
        const width=Math.min(20,Math.max(c.colSpan||1,1))
        for(let j=0;j<width;j++){
          if(values.length>=20){cut=true;break}
          const item=j===0?text.slice(0,360):''
          carry[values.length]={left:Math.min(c.rowSpan||1,380)-1,text:item}
          values.push(item)
        }
      }
      carried()
      if (!values.some(Boolean)) continue
      const allHead = cells.every(c => c.matches('th:not([scope=row]),[role=columnheader]'))
      if (allHead || tr.closest('thead') || (!rows.length && !keys.length && values.length>1 &&
          /課程名稱|科目名稱|課名|課號|course (title|name|code)|學年度|學年期|學期別|科目代號|社團名稱|導師姓名|活動名稱|服務學習名稱|職稱|club name|advisor name|activity name/i.test(values.join(' ')) &&
          !values.some(x=>/^\d/.test(x)))) {
        if (rows.length && JSON.stringify(keys)!==JSON.stringify(values)) {
          if(portfolio || relevant.test([name,...keys,document.title].join(' '))) add(name,keys,rows)
          rows=[]
        }
        keys = values
      } else if (cells.length>=2 && cells.length===values.length && !keys.length && cells.length%2===0 &&
                 cells.every((c,i)=>c.matches('th,[role=rowheader]')===(i%2===0))) {
        for (let i=0;i<values.length;i+=2) rows.push(values.slice(i,i+2))
      } else {
        if(!keys.length && cells.some(c=>c.dataset.label||c.dataset.title))
          keys=cells.slice(0,20).map(c=>compact(c.dataset.label||c.dataset.title))
        rows.push(values)
      }
    }
    if (portfolio || relevant.test([name,...keys,...rows.slice(0,6).flat()].join(' ')) || relevant.test(document.title))
      add(name,keys,rows)
  }
  // A single section can mix a table, a timeline and linked entries.
  const sections=new Map()
  for(const el of document.querySelectorAll(items+',.card-body,main li,article li,section li')) {
    if(!visible(el)||captured.has(el)||el.closest(exclude+',table,[role=grid],[role=table]')||
       el.querySelector('table,li,'+items)||el.parentElement?.closest(items)&&!el.matches(items)||
       (!portfolio && el.querySelector('a'))) continue
    if(count>=380){cut=true;break}
    let text=read(el,360)
    if(!text||/刪除|修改|編輯|送出|申請|取消|報名|登出|登入|問卷|\b(?:delete|remove|edit|cancel|submit|save|withdraw|sign out|log out|apply|download|print|register|survey)\b/i.test(text)||
       (!portfolio && !relevant.test(text))) continue
    const area=el.closest('section,article,main,[role=main],.card')
    const name=heading(el)||read(area?.querySelector('h1,h2,h3,h4,.card-header,.title'),80)
    if(seen.has(name+'\n'+text))continue
    seen.add(name+'\n'+text)
    const record=[]
    const first=portfolio && read(el.querySelector('.item-title,.record-title,.card-title,.title,h3,h4,h5,h6,strong'))
    if(first && text.startsWith(first)){
      record.push(first)
      text=text.slice(first.length).trim()
    }
    if(text)record.push(text)
    if(!sections.has(name))sections.set(name,[])
    sections.get(name).push(record)
    if(seen.size>500){cut=true;break}
  }
  for(const [name,rows] of sections)add(name,[],rows)
  const out = {kind,groups,actions,cut}
  if (!count && !actions.length) return null
  while (JSON.stringify(out).length>220000 && groups.length) {
    const last=groups[groups.length-1]
    if (last.rows.length>2) last.rows.length=Math.floor(last.rows.length/2)
    else groups.pop()
    out.cut=true
  }
  return out
}
