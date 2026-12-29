import { parseCalendar } from './import'

self.onmessage = (event: MessageEvent<{ text: string; today: string }>) => {
  try {
    self.postMessage(parseCalendar(event.data.text, event.data.today))
  } catch {
    self.postMessage(null)
  }
}
