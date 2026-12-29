import { android, saveOnAndroid } from './android.ts'

export function downloadFile(name: string, content: string, type: string) {
  if (android) return saveOnAndroid(name, content)
  const url = URL.createObjectURL(new Blob([content], { type }))
  const link = document.createElement('a')
  link.href = url
  link.download = name
  document.body.append(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 20000)
}
