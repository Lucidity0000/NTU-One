import { asset, portable } from '../lib/assets'
import { android } from '../lib/android'
import { useState } from 'react'
import {
  ArrowUpRight,
  Download,
  ExternalLink as ExternalIcon,
  FileUp,
  GraduationCap,
  Laptop,
  LogOut,
  RefreshCw,
  X,
  Smartphone,
  UserRound,
} from 'lucide-react'
import { Avatar } from '../App'
import { useApp } from '../state'
import { portal, support } from '../lib/model'
import type { Language } from '../lib/model'
import { sampleBoard } from '../lib/sample'
import { ConfirmAction, DialogHeader, ExternalLink, FilterTabs, IconButton } from './Common'
import { BackupControls } from './Backup'

function LanguagePicker() {
  const { lang, t, setLanguage } = useApp()
  return (
    <FilterTabs<Language>
      label={t('Language', '語言')}
      value={lang}
      set={setLanguage}
      tabs={[
        ['en', 'English'],
        ['zh', '繁體中文'],
      ]}
    />
  )
}
export function ProfileMenu() {
  const {
    t,
    profile,
    setProfile,
    name,
    workspace,
    close,
    open,
    changeWorkspace,
    installed,
    ready,
    online,
    sync,
    syncing,
    lastSync,
    signOut,
    notify,
  } = useApp()
  const [displayName, setName] = useState(profile.name)
  const demo = workspace === 'demo'
  const connected = workspace === 'connected'
  return (
    <>
      <div className="account-head">
        <Avatar />
        <div>
          <h2 id="dialog-heading">{name}</h2>
          <p>
            {demo
              ? t('Demo · Sample courses', '示範 · 範例課程')
              : connected
                ? t('NTU COOL · Connected', 'NTU COOL · 已連線')
                : android
                  ? t('On this device', '此裝置')
                  : t('In this browser', '此瀏覽器')}
          </p>
        </div>
        <IconButton icon={X} label={t('Close', '關閉')} onClick={close} />
      </div>
      <div className="account-options">
        <div className="account-lang">
          <LanguagePicker />
        </div>
        {workspace === 'personal' && (
          <form
            className="profile-form"
            onSubmit={(e) => {
              e.preventDefault()
              const updated = displayName.trim()
              setName(updated)
              setProfile((p) => ({ ...p, name: updated }))
              notify(t('Name saved', '已儲存姓名'))
            }}
          >
            <label className="field">
              {t('Display name', '顯示名稱')}
              <input
                value={displayName}
                maxLength={50}
                onChange={(e) => setName(e.target.value)}
                placeholder={t('Student', '同學')}
              />
            </label>
            <button disabled={displayName === profile.name} className="btn secondary">
              {t('Save', '儲存')}
            </button>
          </form>
        )}
        {!connected && (
          <>
            <div className="account-rows">
              <button onClick={() => changeWorkspace(demo ? 'personal' : 'demo')}>
                <UserRound size={18} />
                {demo ? t('Exit demo', '離開示範') : t('Explore demo', '查看示範')}
              </button>
              <button onClick={() => open({ kind: 'import' })}>
                <FileUp size={18} />
                {t('Import calendar', '匯入行事曆')}
              </button>
            </div>
            {!demo && <BackupControls />}
          </>
        )}
        {!installed && !portable && (
          <div className="account-rows">
            <button onClick={() => open({ kind: 'install' })}>
              <Download size={18} />
              {t('Install app', '安裝應用程式')}
            </button>
          </div>
        )}
        {connected ? (
          <>
            <div className="account-rows">
              <button
                disabled={syncing || !online}
                onClick={() => {
                  close()
                  sync()
                }}
              >
                <RefreshCw size={18} />
                {syncing ? t('Syncing…', '同步中…') : t('Sync now', '立即同步')}
              </button>
              <button onClick={signOut}>
                <LogOut size={18} />
                {t('Sign out', '登出')}
              </button>
            </div>
            <div className="account-info">
              <p>
                {t('Last synced at ', '上次同步時間 ')}
                {lastSync.replace('T', ' ')} · {t('Taipei', '臺北')}
              </p>
              <p>
                {t(
                  'Sync only reads from NTU COOL. Your planner changes stay in this tab until sign-out.',
                  '同步只會讀取 NTU COOL 資料。個人變更只會保留於此分頁，直到登出。',
                )}
              </p>
            </div>
          </>
        ) : (
          ready && (
            <>
              <div className="account-rows">
                <a href="/api/connect">
                  <GraduationCap size={18} />
                  {t('Connect NTU COOL', '連線至 NTU COOL')}
                  <ArrowUpRight size={16} />
                </a>
              </div>
              <div className="account-info">
                <p>
                  {t(
                    'Sign in on NTU’s website for read-only sync of courses, announcements, deadlines and grades.',
                    '在校方網站登入，即可唯讀同步課程、公告、期限與成績。',
                  )}
                </p>
              </div>
            </>
          )
        )}
        <div className="account-info">
          {demo && (
            <ConfirmAction
              button={t('Reset demo data', '重設示範資料')}
              confirm={t('Reset demo', '重設示範')}
              detail={t(
                'Restore the original sample courses and remove your edits to the demo? Saved courses outside the demo will be kept.',
                '還原範例並移除示範中的變更？其他已儲存的課程會保留。',
              )}
              action={() => changeWorkspace('demo', sampleBoard())}
            />
          )}
          {android ? (
            <p>{t('Android app · Saved on this device', 'Android 版 · 僅儲存於此裝置')}</p>
          ) : portable ? (
            <p>{t('Standalone copy · Saved on this device', '單機版 · 僅儲存於此裝置')}</p>
          ) : (
            installed && <p>{t('Installed on this device', '已安裝於此裝置')}</p>
          )}
          <p>{t('All dates and times use Taipei time (UTC+8).', '日期與時間皆採用臺北時間 (UTC+8)。')}</p>
        </div>
      </div>
    </>
  )
}

export function Help() {
  const { t, lang, workspace, open } = useApp()
  const help = lang === 'zh' ? support + 'cool-support/' : support + 'en/coolsupport/'
  return (
    <>
      <DialogHeader heading={t('Help & support', '說明與支援')} />
      <div className="dialog-body help-content stack">
        <h3>{t('Getting started', '開始使用')}</h3>
        <p>
          {t(
            'This independent app starts with a demo student. Choose Exit demo from the avatar menu to add your own courses, or import a saved calendar.',
            '此非官方應用程式預設使用示範學生。請點選頭像並選擇「離開示範」，或匯入已儲存的行事曆。',
          )}
        </p>
        <div className="btns">
          <button className="btn secondary" onClick={() => open({ kind: 'profile' })}>
            {t('Profile', '個人選單')}
          </button>
          {workspace !== 'connected' && (
            <button className="btn primary" onClick={() => open({ kind: 'import' })}>
              {t('Import calendar', '匯入行事曆')}
            </button>
          )}
        </div>
        <h3>{t('Assignments and grades', '作業與成績')}</h3>
        <p>
          {t(
            'Completing tasks or recording scores here only changes this planner. Sign in to NTU COOL to submit assignments, download course materials, and see official grades.',
            '勾選完成或記錄分數只會影響此計畫。請登入 NTU COOL 繳交作業、下載教材與查看正式成績。',
          )}
        </p>
        <h3>{t('University resources', '校方資源')}</h3>
        <ExternalLink url={portal} className="link">
          {t('NTU COOL portal', 'NTU COOL 平臺')}
        </ExternalLink>
        <a className="link" href={help} target="_blank" rel="noopener noreferrer">
          {t('Official NTU COOL guides', 'NTU COOL 官方操作說明')}
          <ExternalIcon size={15} />
        </a>
        <a className="link" href="mailto:ntucool@ntu.edu.tw">
          ntucool@ntu.edu.tw
        </a>
      </div>
    </>
  )
}

export function Install() {
  const { t, installEvent, setInstallEvent, close } = useApp()
  async function prompt() {
    const result = await installEvent?.prompt()
    setInstallEvent(undefined)
    if (result?.outcome === 'accepted') close()
  }
  return (
    <>
      <DialogHeader heading={t('Install app', '安裝應用程式')} />
      <div className="dialog-body help-content stack">
        <img width="56" height="56" src={asset('/icon.svg')} alt="" />
        <h3>NTU COOL Companion</h3>
        <p>
          {t(
            'Open your planner from your home screen and view saved local data offline after the first online visit.',
            '首次連線開啟後，即可從主畫面啟動，離線查看已儲存的本機資料。',
          )}
        </p>
        {installEvent && (
          <button className="btn primary" onClick={prompt}>
            <Download size={17} />
            {t('Install now', '立即安裝')}
          </button>
        )}
        <h3>
          <Smartphone size={17} /> iPhone & iPad
        </h3>
        <p>
          {t(
            'Open this page in Safari. Tap Share, then Add to Home Screen. Choose Add.',
            '使用 Safari 開啟此頁面。輕觸「分享」並選擇「加入主畫面」，再點選「新增」。',
          )}
        </p>
        <h3>
          <Laptop size={17} />
          {t('Android & desktop', 'Android 與電腦')}
        </h3>
        <p>
          {t(
            'Open this page in Chrome or Edge and choose Install app or Add to Home screen in the browser menu. If the option is missing, open the app in a separate browser tab.',
            '以 Chrome 或 Edge 開啟本頁，從選單選擇「安裝應用程式」或「加入主畫面」。如沒有此選項，請使用獨立瀏覽器分頁開啟。',
          )}
        </p>
      </div>
    </>
  )
}
