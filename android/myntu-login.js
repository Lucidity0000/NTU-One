// Installed by Android for one opted-in myNTU visit. The argument is a fresh
// nonce. Only the origin-scoped message port carries the saved sign-in.
(nonce) => {
  'use strict'
  const origin = 'https://web2.cc.ntu.edu.tw'
  const route = origin + '/p/s/login2/p1.php'
  const challenge = [
    '[role=alert]:not(:empty)', '[role=alertdialog]', '[aria-invalid=true]', 'dialog[open]',
    '[autocomplete=one-time-code]', '[id*=captcha i]', '[class*=captcha i]', '[src*=captcha i]',
    '[id*=challenge i]', '[class*=challenge i]', '[id*=otp i]', '[id*=mfa i]',
    '[id*=error i]:not(:empty)', '[class*=error i]:not(:empty)', 'object', 'embed',
  ].join(',')
  const eligible = () => {
    if (!window.isSecureContext || window !== window.top || location.origin !== origin ||
        location.href !== route || document.visibilityState !== 'visible' ||
        document.forms.length !== 1 || document.querySelector('base') ||
        document.querySelector(challenge)) return null

    // The public form embeds NTU's notice board. Unknown frames may be
    // interactive checks, so leave those pages entirely to the student.
    const frames = document.querySelectorAll('iframe')
    if (frames.length > 1) return null
    if (frames.length) {
      const notice = frames[0]
      if (notice.id !== 'I1' || notice.name !== 'I1' || notice.hasAttribute('srcdoc') ||
          !/^https:\/\/ann\.cc\.ntu\.edu\.tw\/asp\/MContent\.asp\?id=[a-zA-Z0-9]{13}$/.test(notice.src)) return null
    }
    const form = document.forms[0]
    if (form.name !== 'p1' || form.id || form.method !== 'post' || form.noValidate ||
        form.enctype !== 'application/x-www-form-urlencoded' || form.target ||
        form.getAttribute('action') !== 'p1.php' || form.action !== route ||
        document.querySelectorAll('input,select,textarea,button').length !== form.elements.length)
      return null
    const fields = [...form.elements]
    const [account, password, submit, reset] = fields
    const mobile = fields.length === 4
    const known = (el, name, type, id = '') => {
      if (!(el instanceof HTMLInputElement) || el.form !== form || !form.contains(el) ||
          el.type !== type || el.id !== id || el.name !== name || el.matches(':disabled') || el.readOnly ||
          !el.getClientRects().length || el.closest('[inert],[hidden],[aria-hidden=true]')) return false
      const style = getComputedStyle(el)
      return style.visibility === 'visible' && style.opacity !== '0' && style.pointerEvents !== 'none'
    }
    const override = el => ['formaction', 'formtarget', 'formmethod', 'formenctype', 'formnovalidate']
      .some(key => el.hasAttribute(key))
    if (!known(account, 'user', 'text', mobile ? 'exampleInputEmail1' : '') ||
        !known(password, 'pass', 'password', mobile ? 'exampleInputPassword1' : '') ||
        account.maxLength !== -1 || password.maxLength !== -1 || account.value !== '' ||
        password.value !== '' || !submit || override(submit)) return null
    if (mobile) {
      // The official mobile iNTU page served to Android for Grades & rank
      // has no scripts. A native submit button and a separate reset replace
      // the desktop input and verify1 handler. Only accept this exact variant.
      const button = (el, type, label) => {
        if (!(el instanceof HTMLButtonElement) || el.form !== form || !form.contains(el) ||
            el.name || el.id || el.type !== type || el.getAttribute('type') !== type ||
            el.className !== type + 'button btn btn-default' || el.textContent.trim() !== label ||
            el.children.length || el.matches(':disabled') || !el.getClientRects().length ||
            el.closest('[inert],[hidden],[aria-hidden=true]') || override(el) || el.onclick) return false
        const style = getComputedStyle(el)
        return style.visibility === 'visible' && style.opacity !== '0' && style.pointerEvents !== 'none'
      }
      if (frames.length || document.title.trim() !== 'iNTU SSO' ||
          document.querySelector('script,[onclick],[onsubmit],[oninput],[onchange]') ||
          form.onsubmit || typeof window.verify1 !== 'undefined' ||
          account.className !== 'form-control' || password.className !== 'form-control' ||
          account.placeholder !== 'NTU ID' || password.placeholder !== 'Password' ||
          !button(submit, 'submit', '確認送出 Submit') || !button(reset, 'reset', '清除重填 Reset')) return null
    } else if (fields.length !== 3 || typeof window.verify1 !== 'function' ||
        !known(submit, 'Submit', 'submit') || !account.classList.contains('textfield') ||
        !password.classList.contains('textfield') ||
        submit.getAttribute('onclick') !== 'return verify1()' || typeof submit.onclick !== 'function' ||
        !['登入', 'Login'].includes(submit.value)) return null
    return fields
  }

  if (typeof nonce !== 'string' || !/^[a-f0-9]{32}$/.test(nonce)) return false
  const original = eligible()
  if (!original) return false
  const form = original[0].form
  const verify = window.verify1
  const click = original[2].onclick
  const unchanged = () => {
    const fields = eligible()
    return fields && fields[0].form === form && fields.length === original.length && fields.every((field, i) => field === original[i]) &&
      verify === window.verify1 && click === fields[2].onclick
  }

  let port, timer, closed = false
  const cancelEvents = ['pointerdown', 'touchstart', 'keydown', 'beforeinput', 'input', 'change',
    'paste', 'submit', 'visibilitychange', 'pagehide']
  const close = () => {
    closed = true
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
      const [account, password, submit] = original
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
        // Use the page's own submit action and preserve its validation and later checks.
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
