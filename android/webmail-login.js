// Explicit opt-in for the official student Webmail login only. No mailbox URL,
// hidden form data or credentials are passed back to Android.
(nonce) => {
  'use strict'
  const origin = 'https://wmail1.cc.ntu.edu.tw'
  const route = origin + '/rc/index.php'
  const action = '/rc/?_task=login'
  const challenge = [
    'base', 'iframe', 'object', 'embed', 'dialog[open]', '[role=alertdialog]',
    '[role=alert]:not(:empty)', '[aria-invalid=true]', '[autocomplete=one-time-code]',
    '[id*=captcha i]', '[class*=captcha i]', '[src*=captcha i]', '[id*=challenge i]',
    '[class*=challenge i]', '[id*=otp i]', '[id*=mfa i]', '[id*=error i]:not(:empty)',
    '[class*=error i]:not(:empty)', '#messagestack:not(:empty)',
  ].join(',')
  const eligible = () => {
    if (!window.isSecureContext || window !== window.top || location.origin !== origin ||
        location.href !== route || document.visibilityState !== 'visible' || !document.hasFocus() ||
        window.rcmail?.env?.task !== 'login' || !document.body?.classList.contains('task-login') ||
        document.querySelector(challenge) || document.forms.length !== 1) return null
    const form = document.forms[0]
    if (form.name !== 'login-form' || form.id !== 'login-form' || form.method !== 'post' ||
        form.noValidate || form.target || form.enctype !== 'application/x-www-form-urlencoded' ||
        form.getAttribute('action') !== action || form.action !== origin + action ||
        form.elements.length !== 8 || document.querySelectorAll('input,select,textarea,button').length !== 8)
      return null
    const fields = [...form.elements]
    const [state, task, step, zone, redirect, account, password, submit] = fields
    if (fields.some(el => el.form !== form || !form.contains(el) || el.matches(':disabled,[form]')))
      return null

    // Leave the official anti-CSRF value opaque. Neither copy it nor recreate the form.
    const hidden = (el, name, id = '') => el instanceof HTMLInputElement &&
      el.type === 'hidden' && el.name === name && el.id === id
    if (!hidden(state, '_token') || !state.matches('[value]:not([value=""])') ||
        !hidden(task, '_task') || task.value !== 'login' ||
        !hidden(step, '_action') || step.value !== 'login' ||
        !hidden(zone, '_timezone', 'rcmlogintz') || !/^[A-Za-z0-9/_+.-]{1,64}$/.test(zone.value) ||
        !hidden(redirect, '_url', 'rcmloginurl') || redirect.value !== '') return null
    const usable = el => {
      if (!el.getClientRects().length || el.closest('[inert],[hidden],[aria-hidden=true],[aria-disabled=true]'))
        return false
      for (let p = el; p; p = p.parentElement) {
        const css = getComputedStyle(p)
        if (css.visibility !== 'visible' || css.opacity === '0' || css.pointerEvents === 'none') return false
      }
      return true
    }
    // Required inputs report whether empty without returning any user-entered value.
    const empty = (el, name, id, type) => el instanceof HTMLInputElement &&
      el.name === name && el.id === id && el.type === type && !el.readOnly && el.required &&
      el.validity.valueMissing && el.maxLength === -1 && el.classList.contains('form-control') && usable(el)
    if (!empty(account, '_user', 'rcmloginuser', 'text') ||
        !empty(password, '_pass', 'rcmloginpwd', 'password') ||
        !(submit instanceof HTMLButtonElement) || submit.type !== 'submit' ||
        submit.name || submit.id !== 'rcmloginsubmit' || !usable(submit) ||
        submit.matches('[formaction],[formtarget],[formmethod],[formenctype],[formnovalidate],[onclick]'))
      return null
    return fields
  }

  if (typeof nonce !== 'string' || !/^[a-f0-9]{32}$/.test(nonce)) return false
  const original = eligible()
  if (!original) return false
  const form = original[0].form
  const app = window.rcmail
  let changed = false
  const observer = new MutationObserver(() => { changed = true })
  observer.observe(form, { childList: true, subtree: true, attributes: true })
  const unchanged = () => {
    const fields = eligible()
    return !changed && !observer.takeRecords().length && app === window.rcmail && fields &&
      fields[0].form === form && fields.every((field, i) => field === original[i])
  }

  let port, timer, closed = false
  const cancelEvents = ['pointerdown', 'touchstart', 'keydown', 'beforeinput', 'input', 'change',
    'paste', 'submit', 'visibilitychange', 'pagehide']
  const close = () => {
    closed = true
    observer.disconnect()
    clearTimeout(timer)
    window.removeEventListener('message', receive)
    for (const type of cancelEvents) window.removeEventListener(type, close, true)
    if (port) { port.onmessage = null; port.close() }
  }
  const receive = event => {
    if (closed || port || event.data !== nonce || event.ports.length !== 1 ||
        (event.source && event.source !== window)) return
    window.removeEventListener('message', receive)
    port = event.ports[0]
    if (!unchanged()) {
      port.postMessage('skip')
      close()
      return
    }
    port.onmessage = reply => {
      if (closed) return
      let sent = false, filled = false
      const [account, password, submit] = original.slice(5)
      try {
        if (!unchanged()) return
        let data
        try { data = JSON.parse(reply.data) } catch { return }
        if (!Array.isArray(data) || data.length !== 2) return
        const [name, secret] = data
        if (typeof name !== 'string' || typeof secret !== 'string' ||
            !/^[a-zA-Z0-9][a-zA-Z0-9_.-]{0,23}$/.test(name) ||
            secret.length < 1 || secret.length > 24 || /[\r\n\0]/.test(secret)) return
        filled = true
        account.value = name
        password.value = secret
        if (!account.validity.valid || !password.validity.valid) return
        // Let the official button perform normal validation and verification.
        window.removeEventListener('submit', close, true)
        submit.click()
        sent = true
      } finally {
        if (!sent) {
          if (filled) { password.value = ''; account.value = '' }
          port.postMessage('skip')
        }
        close()
      }
    }
    port.postMessage('ready')
  }
  window.addEventListener('message', receive)
  for (const type of cancelEvents) window.addEventListener(type, close, true)
  timer = setTimeout(close, 15000)
  return true
}
