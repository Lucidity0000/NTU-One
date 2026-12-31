// Run only inside an explicitly requested NTU COOL sign-in. The only argument is a
// single-use identifier. Passwords never appear in script source, URLs or callbacks.
(nonce) => {
  'use strict'
  const origin = 'https://adfs.ntu.edu.tw'
  const path = '/adfs/ls/'
  const route = location.href
  const eligible = () => {
    if (!window.isSecureContext || window !== window.top || location.origin !== origin ||
        location.pathname !== path || location.href !== route || location.hash ||
        document.visibilityState !== 'visible' || document.forms.length !== 1) return null
    const form = document.forms[0]
    if (form.id !== 'MainForm' || form.method !== 'post' ||
        form.enctype !== 'application/x-www-form-urlencoded' ||
        (form.target && form.target !== '_self') || document.querySelector('base') ||
        !form.hasAttribute('action')) return null
    const page = new URL(route)
    let dest
    try { dest = new URL(form.action) } catch { return null }
    if ([...page.searchParams].length !== 3 || [...dest.searchParams].length !== 3) return null
    if (page.username || page.password || dest.username || dest.password ||
        dest.origin !== origin || dest.pathname !== path || dest.hash) return null
    for (const name of ['SAMLRequest', 'SigAlg', 'Signature']) {
      const values = page.searchParams.getAll(name)
      if (values.length !== 1 || !values[0] || dest.searchParams.getAll(name).length !== 1 ||
          dest.searchParams.get(name) !== values[0]) return null
    }
    const fields = [...form.elements].filter(x => x.type !== 'hidden' && x.tagName !== 'FIELDSET')
    if (fields.length !== 3) return null
    const [account, password, submit] = fields
    const known = (el, part, type) => {
      if (!(el instanceof HTMLInputElement) || el.form !== form || el.type !== type ||
          el.id !== 'ContentPlaceHolder1_' + part || el.name !== 'ctl00$ContentPlaceHolder1$' + part ||
          el.matches(':disabled') || el.readOnly || !el.getClientRects().length ||
          el.closest('[inert], [hidden], [aria-hidden=true]')) return false
      const style = getComputedStyle(el)
      return style.visibility === 'visible' && style.opacity !== '0' && style.pointerEvents !== 'none'
    }
    if (!known(account,'UsernameTextBox','text') || !known(password,'PasswordTextBox','password') ||
        !known(submit,'SubmitButton','submit') || account.value || password.value ||
        account.maxLength !== 24 || password.maxLength !== 24 ||
        ['formaction','formtarget','formmethod','formenctype'].some(s => submit.hasAttribute(s)) ||
        document.querySelector('[role=alert]:not(:empty), [autocomplete=one-time-code], [id*=captcha i], iframe[src*=captcha i]'))
      return null
    return fields
  }

  const original = eligible()
  if (!original) return false
  const action = original[0].form.action
  let port
  const close = () => {
    window.removeEventListener('message', receive)
    if (port) { port.onmessage = null; port.close() }
  }
  const receive = event => {
    if (event.data !== nonce || event.ports.length !== 1 || port) return
    window.removeEventListener('message', receive)
    port = event.ports[0]
    port.onmessage = reply => {
      const fields = eligible()
      if (!fields || fields[0].form.action !== action || fields.some((field, i) => field !== original[i])) {
        port.postMessage('skip')
        close()
        return
      }
      const [account, password, submit] = fields
      let sent = false
      try {
        const [name, secret] = JSON.parse(reply.data)
        if (typeof name !== 'string' || typeof secret !== 'string' ||
            !/^[a-zA-Z0-9][a-zA-Z0-9_.-]{0,23}$/.test(name) ||
            secret.length < 1 || secret.length > 24 || /[\r\n\0]/.test(secret)) return
        account.value = name
        password.value = secret
        if (!account.validity.valid || !password.validity.valid) return
        // The university's own button preserves the normal sign-in and MFA flow.
        submit.click()
        sent = true
      } finally {
        if (!sent) {
          password.value = ''
          account.value = ''
          port.postMessage('skip')
        }
        close()
      }
    }
    port.postMessage('ready')
  }
  window.addEventListener('message', receive)
  window.addEventListener('pagehide', close, { once:true })
  setTimeout(close, 15000)
  return true
}
