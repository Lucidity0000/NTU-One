import { useRef, useState } from 'react'
import { Archive, Download, FileUp, RotateCcw } from 'lucide-react'
import { backupLimit, makeBackup, readBackup } from '../lib/backup'
import { downloadFile } from '../lib/download'
import { useApp } from '../state'
import { DialogHeader } from './Common'
import type { Board } from '../lib/model'

function hasItems(board: Board) {
  return !!(board.courses.length || board.tasks.length || board.events.length || board.grades.length)
}

function DownloadBackup() {
  const { today, board, workspace, t } = useApp()
  if (workspace !== 'personal' || !hasItems(board)) return null
  return (
    <button
      className="btn secondary"
      onClick={() => downloadFile('NTU-COOL-' + today + '.json', makeBackup(board), 'application/json')}
    >
      <Download size={16} />
      {t('Download backup', '下載備份')}
    </button>
  )
}

export function BackupControls() {
  const { t, open } = useApp()
  return (
    <section className="panel settings-block">
      <h2>
        <Archive size={20} />
        {t('Planner backup', '計畫備份')}
      </h2>
      <p>
        {t(
          'Move your personal planner to another device. Keep the file private as it includes your notes and grades.',
          '將個人計畫移至其他裝置。備份包含筆記與成績，請妥善保管檔案。',
        )}
      </p>
      <div className="btns">
        <DownloadBackup />
        <button className="btn secondary" onClick={() => open({ kind: 'restore' })}>
          <RotateCcw size={16} />
          {t('Restore backup', '還原備份')}
        </button>
      </div>
    </section>
  )
}

export function RestoreBackup() {
  const { t, close, board, notify, importPersonal } = useApp()
  const input = useRef<HTMLInputElement>(null)
  const [backup, setBackup] = useState<ReturnType<typeof readBackup>>()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const replace = hasItems(board)
  const preview = async (file: File) => {
    setBackup(undefined)
    setError('')
    setBusy(true)
    try {
      if (file.size > backupLimit) throw new Error('File too large')
      setBackup(readBackup(await file.text()))
    } catch {
      setError(
        t('Choose a valid NTU COOL Companion backup file.', '請選擇有效的 NTU COOL 學習助手備份檔。'),
      )
    } finally {
      setBusy(false)
    }
  }
  const restore = () => {
    if (!backup || busy) return
    if (!importPersonal(backup.board)) {
      setError(
        t(
          'Storage unavailable or full. Your planner is unchanged.',
          '儲存空間不足或無法使用。原有計畫未變更。',
        ),
      )
      return
    }
    notify(t('Personal planner restored', '已還原個人計畫'))
  }
  return (
    <>
      <DialogHeader heading={t('Restore backup', '還原備份')} />
      <div className="dialog-body stack import-body">
        <p>
          {t(
            'Choose a .json backup from this app. The file stays on your device.',
            '選擇此應用程式匯出的 .json 備份檔。檔案只會留在此裝置。',
          )}
        </p>
        <input
          hidden
          type="file"
          ref={input}
          accept=".json,application/json"
          onChange={(event) => {
            const file = event.target.files?.[0]
            event.target.value = ''
            if (file) preview(file)
          }}
        />
        <button className="file-pad" disabled={busy} onClick={() => input.current?.click()}>
          <FileUp size={26} />
          <b>
            {backup
              ? t('Choose a different file', '選擇其他檔案')
              : t('Choose a backup file', '選擇備份檔案')}
          </b>
        </button>
        {backup && (
          <div role="status" className="stack">
            <p className="preview-summary">
              {t('Saved', '儲存時間')} · {backup.saved.replace('T', ' ')} · {t('Taipei', '臺北')}
            </p>
            <ul className="preview-list">
              <li>
                <span>{t('Courses', '課程')}</span>
                <span>{backup.board.courses.length}</span>
              </li>
              <li>
                <span>{t('Tasks', '作業')}</span>
                <span>{backup.board.tasks.length}</span>
              </li>
              <li>
                <span>{t('Events', '行程')}</span>
                <span>{backup.board.events.length}</span>
              </li>
              <li>
                <span>{t('Grades', '成績')}</span>
                <span>{backup.board.grades.length}</span>
              </li>
            </ul>
            {replace && (
              <div className="confirm-area">
                <p>
                  {t(
                    'This will replace your current personal planner. Download a copy first to keep it.',
                    '還原後會取代目前的個人計畫。如需保留原有資料，請先下載備份。',
                  )}
                </p>
                <div className="btns">
                  <DownloadBackup />
                </div>
              </div>
            )}
          </div>
        )}
        {error && (
          <p role="alert" className="form-error">
            {error}
          </p>
        )}
      </div>
      <div className="form-bottom">
        <button className="btn secondary" onClick={close}>
          {t('Cancel', '取消')}
        </button>
        <button
          className={'btn ' + (replace ? 'danger' : 'primary')}
          disabled={!backup || busy}
          onClick={restore}
        >
          {replace ? t('Replace planner', '取代計畫') : t('Restore', '還原')}
        </button>
      </div>
    </>
  )
}
