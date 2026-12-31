// Resolve the actual server's special-use folder. Pass no credentials or messages.
(box, provider) => {
  'use strict'
  const names = {
    drafts: ['drafts', 'draft', '草稿', '草稿匣', '草稿箱'],
    sent: ['sent', 'sent mail', 'sent items', 'sent-mail', '寄件備份', '寄件匣', '已傳送', '已寄出', '已寄件'],
    junk: ['junk', 'junk mail', 'junk e-mail', 'spam', '垃圾郵件', '廣告信', '垃圾信件', '垃圾信'],
    trash: ['trash', 'deleted items', 'deleted messages', '刪除的郵件', '垃圾桶', '已刪除', '資源回收桶']
  }
  if (!Object.hasOwnProperty.call(names,box) || ![0,1].includes(provider) ||
      !isSecureContext || window !== top || location.origin !== 'https://wmail1.cc.ntu.edu.tw' ||
      !location.pathname.startsWith(provider === 0 ? '/rc/' : '/imp/') ||
      document.querySelector('input[type=password],form#login-form,form#imp_login,[autocomplete=one-time-code],[src*=captcha i],[id*=captcha i],[class*=captcha i],[aria-invalid=true],#messagestack .error')) return null
  const selectors = provider === 0 ? '#mailboxlist a[href]' :
    '#folderTree a[href], #horde-sidebar a[href], #imp-sidebar a[href], #folderlist a[href]'
  const matches = []
  for(const anchor of document.querySelectorAll(selectors)) {
    let link
    try { link = new URL(anchor.href, location.href) } catch { continue }
    if(link.origin!==location.origin || link.hash || link.username || link.password || anchor.hasAttribute('download') ||
       (anchor.target && anchor.target!=='_self') || anchor.closest('[aria-disabled=true]')) continue
    let name
    if (provider === 0) {
      if(!/^\/rc\/(?:index\.php)?$/.test(link.pathname) || link.searchParams.get('_task')!=='mail' ||
          link.searchParams.getAll('_task').length!==1 || link.searchParams.getAll('_mbox').length!==1 ||
          [...link.searchParams.keys()].some(k=>!['_task','_mbox'].includes(k))) continue
      name=link.searchParams.get('_mbox')
    } else {
      if(!/^\/imp\/(?:mailbox|index)\.php$/.test(link.pathname) ||
         link.searchParams.getAll('mailbox').length + link.searchParams.getAll('mbox').length !== 1 ||
         link.searchParams.getAll('page').length > 1 ||
         (link.searchParams.has('page') && !/^[0-9]{1,8}$/.test(link.searchParams.get('page'))) ||
         [...link.searchParams.keys()].some(k=>!['mailbox','page','mbox'].includes(k))) continue
      name=link.searchParams.get('mailbox') || link.searchParams.get('mbox')
    }
    if(!name || !name.trim() || name.length>260 || /[\x00-\x1f\x7f]/.test(name)) continue
    const item=anchor.closest('li')
    const candidates=[name.replace(/^inbox[./]/i,''),anchor.textContent.replace(/\s*\([0-9]+\)\s*$/,'')]
    const signals = Object.keys(names).filter(key => item?.classList.contains(key) ||
      candidates.some(v => names[key].includes(v.trim().toLowerCase())))
    if (signals.length !== 1 || signals[0] !== box) continue
    matches.push(link.href)
  }
  const choices=[...new Set(matches)]
  if(choices.length!==1) return false
  if(choices[0]!==location.href) location.replace(choices[0])
  return true
}
