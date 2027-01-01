import { useEffect, useRef, useState } from 'react'
import { CalendarCheck, FileUp, FileText } from 'lucide-react'
import { useApp } from '../state'
import { portal } from '../lib/model'
import type { CalendarData } from '../lib/import'
import { mergeCalendar } from '../lib/calendar'
import { dayOf, formatDay } from '../lib/time'
import { DialogHeader, ExternalLink } from './Common'

export function ImportCalendar() {
  const { t, lang, close, today, notify, loadPersonal, importPersonal } = useApp()
  const [preview, setPreview] = useState<CalendarData>()
  const [fileName, setFileName] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const cleanup = useRef<() => void>(() => {})
  const fileInput = useRef<HTMLInputElement>(null)
  useEffect(() => () => cleanup.current(), [])
  const previewFile = async (file: File) => {
    cleanup.current()
    setPreview(undefined)
    setError('')
    if (file.size > 2000000) {
      setError(t('Choose an .ics file smaller than 2 MB.', '請選擇小於 2 MB 的 .ics 檔案。'))
      return
    }
    setFileName(file.name)
    setBusy(true)
    const fail = () => {
      cleanup.current()
      setError(
        t(
          'Could not read this calendar. Choose a valid .ics file.',
          '無法讀取此行事曆。請選擇有效的 .ics 檔案。',
        ),
      )
      setBusy(false)
    }
    try {
      // Keep expensive or malformed recurrence rules off the UI thread.
      const worker = window.__coolAssets?.worker
        ? new Worker(window.__coolAssets.worker, { type: 'module' })
        : new Worker(new URL('../lib/import.worker.ts', import.meta.url), { type: 'module' })
      const timer = setTimeout(fail, 10000)
      cleanup.current = () => {
        clearTimeout(timer)
        worker.terminate()
      }
      worker.onerror = fail
      worker.onmessage = (event: MessageEvent<CalendarData | null>) => {
        cleanup.current()
        setBusy(false)
        const data = event.data
        if (!data || (!data.events.length && !data.tasks.length)) {
          setError(
            t(
              'No supported events or tasks were found. Try a different .ics file.',
              '找不到可匯入的行程或待辦事項，請選擇其他 .ics 檔案。',
            ),
          )
          return
        }
        setPreview(data)
      }
      worker.postMessage({ text: await file.text(), today })
    } catch {
      fail()
    }
  }
  const proceed = () => {
    if (!preview) return
    const merged = mergeCalendar(loadPersonal(), preview)
    if (!importPersonal(merged)) {
      setError(
        t(
          'Could not save this calendar. Check available storage or try a smaller file.',
          '無法儲存行事曆。請檢查可用儲存空間，或選擇較小的檔案。',
        ),
      )
      return
    }
    notify(t('Calendar imported into your personal planner', '已匯入至個人計畫'))
  }
  const examples = preview ? [...preview.tasks, ...preview.events].slice(0, 5) : []
  return (
    <>
      <DialogHeader heading={t('Import calendar', '匯入行事曆')} />
      <div className="dialog-body stack import-body">
        {!preview && (
          <>
            <p>
              {t(
                'In your NTU COOL calendar, choose Calendar Feed and download the .ics file. If the calendar opens in another app, save it as an iCalendar file first.',
                '在 NTU COOL 行事曆中選擇「行事曆資訊提供」，下載 .ics 檔案。如果用其他應用程式開啟，請先匯出為 iCalendar 檔案。',
              )}
            </p>
            <ExternalLink url={portal + '/calendar'} className="link">
              {t('Open NTU COOL calendar', '開啟 NTU COOL 行事曆')}
            </ExternalLink>
          </>
        )}
        <input
          ref={fileInput}
          type="file"
          accept=".ics,text/calendar"
          hidden
          onChange={(e) => {
            const file = e.target.files?.[0]
            e.target.value = ''
            if (file) previewFile(file)
          }}
        />
        <button
          type="button"
          className="file-pad"
          onClick={() => fileInput.current?.click()}
          disabled={busy}
          onDragOver={(e) => e.preventDefault()}
          onDrop={(e) => {
            e.preventDefault()
            const file = e.dataTransfer.files[0]
            if (file && !busy) previewFile(file)
          }}
        >
          {preview ? <FileText size={26} /> : <FileUp size={26} />}
          <b>
            {busy
              ? t('Reading calendar…', '讀取行事曆中…')
              : preview
                ? fileName
                : t('Choose an .ics file', '選擇 .ics 檔案')}
          </b>
          <small>
            {preview
              ? t('Choose a different file', '選擇其他檔案')
              : t('Or drop it here · Up to 2 MB', '或拖放至此 · 上限 2 MB')}
          </small>
        </button>
        {preview && (
          <>
            <p className="preview-summary">
              {preview.courses.length}
              {t(preview.courses.length === 1 ? ' course' : ' courses', ' 門課程')} · {preview.tasks.length}
              {t(preview.tasks.length === 1 ? ' task' : ' tasks', ' 項作業')} · {preview.events.length}
              {t(preview.events.length === 1 ? ' event' : ' events', ' 個行程')}
            </p>
            <ul className="preview-list">
              {examples.map((item) => (
                <li key={item.id}>
                  <span className="ellip">{item.title}</span>
                  <span>
                    {'due' in item && !item.due
                      ? t('No due date', '無截止日期')
                      : formatDay(dayOf('due' in item ? item.due : item.start), lang)}
                  </span>
                </li>
              ))}
            </ul>
            {preview.skipped > 0 && (
              <p>
                {t('Skipped cancelled or unreadable items', '已略過取消或無法讀取的項目')} ·{' '}
                {preview.skipped}
              </p>
            )}
            {preview.truncated && (
              <p className="notice warning">
                {t(
                  'Partial import. Recurring dates are limited to one year ago through two years ahead, up to 2,000 items per file.',
                  '僅匯入部分資料。重複行程限過去一年至未來兩年，每個檔案最多 2,000 筆。',
                )}
              </p>
            )}
            <p>
              {t(
                'Importing opens your personal planner and updates matching entries. Your personal dates, completion status and private notes are preserved.',
                '匯入後將開啟個人計畫並更新相同項目，保留自訂期限、完成狀態與私人筆記。',
              )}
            </p>
          </>
        )}
        {error && (
          <p role="alert" className="form-error">
            {error}
          </p>
        )}
        {!preview && (
          <p className="privacy">
            {t(
              'This file stays on this device. Import an updated copy to refresh dates. Keep your calendar feed link private.',
              '檔案只會留在此裝置。再次匯入新檔即可更新日期。請勿分享私人行事曆連結。',
            )}
          </p>
        )}
      </div>
      <div className="form-bottom">
        <button className="btn secondary" onClick={close}>
          {t('Cancel', '取消')}
        </button>
        <button type="button" className="btn primary" disabled={!preview || busy} onClick={proceed}>
          <CalendarCheck size={16} />
          {t('Import calendar', '匯入行事曆')}
        </button>
      </div>
    </>
  )
}
