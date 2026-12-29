// Android packages only the static planner. The native activity supplies a
// private message port to this exact origin to save a user-requested file.
export const android = import.meta.env?.MODE === 'android'
let channel: MessagePort | undefined
let pending: string | undefined

if (android) {
  window.addEventListener('message', (event) => {
    if (event.data !== 'NTU_COOL_EXPORT_V1' || event.ports.length !== 1) return
    channel?.close()
    channel = event.ports[0]
    if (pending) {
      channel.postMessage(pending)
      pending = undefined
    }
  })
}

export function saveOnAndroid(name: string, content: string) {
  const message = name + '\n' + content
  if (channel) channel.postMessage(message)
  else pending = message
}
