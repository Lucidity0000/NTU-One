import { asset, portable } from '../lib/assets'
import { android } from '../lib/android'
import { useState } from 'react'
import {
  ArrowUpRight,
  Check,
  ChevronRight,
  CircleHelp,
  Download,
  ExternalLink as ExternalIcon,
  FileUp,
  Globe,
  GraduationCap,
  Laptop,
  LogOut,
  RefreshCw,
  Settings,
  Smartphone,
  UserRound,
} from 'lucide-react'
import { Avatar } from '../App'
import { useApp } from '../state'
import { portal, support } from '../lib/model'
import type { Language } from '../lib/model'
import { sampleBoard } from '../lib/sample'
import { ConfirmAction, DialogHeader, ExternalLink, FilterTabs } from './Common'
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
  const { t, name, workspace, navigate, changeWorkspace, open, signOut, installed } = useApp()
  return (
    <>
      <div className="account-head">
        <Avatar />
        <div>
          <h2 id="dialog-heading">{name}</h2>
          <p>
            {workspace === 'demo'
              ? t('Demo · Sample courses', '示範 · 範例課程')
              : workspace === 'connected'
                ? t('NTU COOL · Connected', 'NTU COOL · 已連線')
                : android
                  ? t('Personal · This device', '個人 · 此裝置')
                  : t('Personal · This browser', '個人 · 此瀏覽器')}
          </p>
        </div>
      </div>
      <div className="account-rows">
        <button onClick={() => navigate('settings')}>
          <Settings size={18} />
          {t('Settings', '設定')}
          <ChevronRight size={16} />
        </button>
        {workspace !== 'connected' ? (
          <>
            <button onClick={() => changeWorkspace(workspace === 'demo' ? 'personal' : 'demo')}>
              <UserRound size={18} />
              {workspace === 'demo'
                ? t('Use personal planner', '使用個人計畫')
                : t('Explore demo', '查看示範')}
            </button>
            <button onClick={() => open({ kind: 'import' })}>
              <FileUp size={18} />
              {t('Import calendar', '匯入行事曆')}
            </button>
          </>
        ) : (
          <button onClick={signOut}>
            <LogOut size={18} />
            {t('Sign out', '登出')}
          </button>
        )}
        <a href={portal} target="_blank" rel="noopener noreferrer">
          <GraduationCap size={18} />
          {t('NTU COOL portal', 'NTU COOL 平臺')}
          <ArrowUpRight size={16} />
        </a>
        {!installed && !portable && (
          <button onClick={() => open({ kind: 'install' })}>
            <Download size={18} />
            {t('Install app', '安裝應用程式')}
          </button>
        )}
      </div>
      <div className="account-lang">
        <LanguagePicker />
      </div>
    </>
  )
}

export function SettingsPage() {
  const {
    t,
    profile,
    setProfile,
    workspace,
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
  const [name, setName] = useState(profile.name)
  const demo = workspace === 'demo'
  const connected = workspace === 'connected'
  return (
    <div className="settings-layout">
      <div className="stack">
        <section className="panel settings-block">
          <h2>
            <UserRound size={21} />
            {t('My planner', '我的計畫')}
          </h2>
          {!connected && (
            <div className="workspace-options">
              <button
                aria-pressed={demo}
                onClick={() => {
                  if (!demo) changeWorkspace('demo')
                }}
              >
                <span>
                  <b>{t('Demo student', '示範學生')}</b>
                  <small>{t('Explore with sample courses and grades.', '使用範例課程和成績體驗。')}</small>
                </span>
                {demo && <Check size={18} />}
              </button>
              <button
                aria-pressed={!demo}
                onClick={() => {
                  if (demo) changeWorkspace('personal')
                }}
              >
                <span>
                  <b>{t('Personal planner', '個人計畫')}</b>
                  <small>
                    {t('Use your own courses, events and tasks.', '使用自己的課程、行程和待辦事項。')}
                  </small>
                </span>
                {!demo && <Check size={18} />}
              </button>
            </div>
          )}
          {workspace === 'personal' && (
            <form
              className="profile-form"
              onSubmit={(e) => {
                e.preventDefault()
                const updated = name.trim()
                setName(updated)
                setProfile((p) => ({ ...p, name: updated }))
                notify(t('Name saved', '已儲存姓名'))
              }}
            >
              <label className="field">
                {t('Display name', '顯示名稱')}
                <input
                  value={name}
                  maxLength={50}
                  onChange={(e) => setName(e.target.value)}
                  placeholder={t('Student', '同學')}
                />
              </label>
              <button disabled={name === profile.name} className="btn secondary">
                {t('Save', '儲存')}
              </button>
            </form>
          )}
          <p>
            {connected
              ? t(
                  'Planner notes for this account are kept in this tab until sign-out. Sync reads course information from NTU COOL.',
                  '此帳號的計畫筆記將儲存於此分頁，直到登出。同步僅讀取 NTU COOL 課程資料。',
                )
              : t(
                  android
                    ? 'Demo and personal data stay separate on this device. Back up your planner before clearing app data or uninstalling.'
                    : 'Demo and personal data stay separate and are saved in this browser. Clearing site data removes both planners.',
                  android
                    ? '示範與個人資料分開儲存在此裝置。清除資料或解除安裝前，請先備份計畫。'
                    : '示範與個人資料分開儲存在此瀏覽器。清除網站資料會刪除這兩份計畫。',
                )}
          </p>
          {demo && (
            <ConfirmAction
              button={t('Reset demo data', '重設示範資料')}
              confirm={t('Reset demo', '重設示範')}
              detail={t(
                'Restore the original sample courses and remove your edits to the demo? Your personal planner will be kept.',
                '還原範例並移除示範中的變更？個人計畫會保留。',
              )}
              action={() => changeWorkspace('demo', sampleBoard())}
            />
          )}
        </section>
        <section className="panel settings-block">
          <h2>
            <GraduationCap size={22} />
            NTU COOL
          </h2>
          {connected ? (
            <>
              <p>
                {t('Last synced at ', '上次同步時間 ')}
                {lastSync.replace('T', ' ')} · {t('Taipei', '臺北')}
              </p>
              <div className="btns">
                <button className="btn primary" disabled={syncing || !online} onClick={() => sync()}>
                  <RefreshCw size={16} />
                  {syncing ? t('Syncing…', '同步中…') : t('Sync now', '立即同步')}
                </button>
                <button className="btn secondary" onClick={signOut}>
                  <LogOut size={16} />
                  {t('Sign out', '登出')}
                </button>
              </div>
            </>
          ) : (
            <>
              <p>
                {ready
                  ? t(
                      'Connect for read-only access to your courses, announcements, deadlines and grades. Sign in on the university website.',
                      '連線後即可讀取課程、公告、截止日期及成績。登入作業將於學校網站完成。',
                    )
                  : t(
                      'Import an .ics calendar file from NTU COOL to bring deadlines and events into your personal planner. Live sync requires a university-approved app connection.',
                      '匯入 NTU COOL 的 .ics 行事曆檔案，即可將截止日期與行程加入個人計畫。即時同步需經學校核准應用程式連線。',
                    )}
              </p>
              <div className="btns">
                {ready && (
                  <a className="btn primary" href="/api/connect">
                    {t('Connect NTU COOL', '連線至 NTU COOL')}
                    <ArrowUpRight size={16} />
                  </a>
                )}
                <button
                  className={'btn ' + (ready ? 'secondary' : 'primary')}
                  onClick={() => open({ kind: 'import' })}
                >
                  <FileUp size={17} />
                  {t('Import calendar', '匯入行事曆')}
                </button>
                <ExternalLink url={portal}>{t('Open NTU COOL', '開啟 NTU COOL')}</ExternalLink>
              </div>
            </>
          )}
        </section>
      </div>
      <div className="stack">
        <section className="panel settings-block">
          <h2>
            <Globe size={20} />
            {t('Language & time', '語言與時間')}
          </h2>
          <LanguagePicker />
          <p>{t('All dates and times use Taipei time (UTC+8).', '日期與時間皆採用臺北時間 (UTC+8)。')}</p>
        </section>
        {workspace === 'personal' && <BackupControls />}
        <section className="panel settings-block">
          <h2>
            <Smartphone size={20} />
            {t('NTU COOL Companion', 'NTU COOL 學習助手')}
          </h2>
          <p>
            {t(
              'An independent student planner for National Taiwan University.',
              '專為國立臺灣大學學生打造的非官方學習計畫表。',
            )}
          </p>
          {android ? (
            <p>{t('Android app · Saved on this device', 'Android 版 · 僅儲存於此裝置')}</p>
          ) : portable ? (
            <p>{t('Standalone copy · Saved on this device', '單機版 · 僅儲存於此裝置')}</p>
          ) : installed ? (
            <p>{t('Installed on this device', '已安裝於此裝置')}</p>
          ) : (
            <button className="btn secondary" onClick={() => open({ kind: 'install' })}>
              <Download size={16} />
              {t('Install app', '安裝應用程式')}
            </button>
          )}
          <button className="link" onClick={() => open({ kind: 'help' })}>
            <CircleHelp size={16} />
            {t('Help & support', '說明與支援')}
          </button>
        </section>
      </div>
    </div>
  )
}

export function Help() {
  const { t, lang, navigate, workspace, open } = useApp()
  const help = lang === 'zh' ? support + 'cool-support/' : support + 'en/coolsupport/'
  return (
    <>
      <DialogHeader heading={t('Help & support', '說明與支援')} />
      <div className="dialog-body help-content stack">
        <h3>{t('Getting started', '開始使用')}</h3>
        <p>
          {t(
            'This independent app starts with a demo student. Choose Personal planner in Settings to start your own, or import a saved calendar.',
            '此非官方應用程式預設使用示範學生。請至設定選擇「個人計畫」，或匯入已儲存的行事曆。',
          )}
        </p>
        <div className="btns">
          <button className="btn secondary" onClick={() => navigate('settings')}>
            {t('Settings', '設定')}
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
