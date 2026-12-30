# NTU COOL Companion for Android

## Install or update

1. Open **NTU-COOL.apk** on a device with Android 8.0 or later. Tap **Update** if you already have this app, or **Install** on a new device. Update in place to keep your planner. If Android asks, allow installation from that file manager temporarily. Leave Play Protect enabled.
2. Tap **NTU COOL** on Home for NTU single sign-on. Use the shortcuts button at the bottom right for courses, calendar, COOL messages and grades. To return to your planner, tap **×**.
3. Tap **NTU Webmail** on Home for the university’s sign-in page. Use **Mail → Mailbox type** to change the default from student ID to a name-based account or Exchange. You can switch between COOL and Webmail at the top of either page. Each service may ask you to sign in separately.
4. For a native inbox, choose **Mail → Sign in to native mail**. The direct mail option supports the university’s student ID and name-based Webmail accounts. Exchange uses the in-app website. Tap the profile picture to change language or open Settings.

This is an independent Android app. It requests Internet access. The native planner and the native mail client run without a browser. The official university websites run inside a separate Android System WebView screen. Keep WebView up to date. If a university page closes unexpectedly, you can retry from the recovery screen. The app does not resubmit a form or message automatically. The app never sends a sign-in to an external browser. NTU controls sign-in requirements, additional verification and session expiration.

## Sign-in and privacy

- For official web sign-in, check the host above the page. COOL uses cool.ntu.edu.tw and adfs.ntu.edu.tw. Student Webmail uses webmail2.ntu.edu.tw and wmail1.cc.ntu.edu.tw. Other accounts can use webmail.ntu.edu.tw or mail.ntu.edu.tw. Do not send passwords or verification codes to anyone. The app has no JavaScript bridge into these pages. Browser cookies may persist as allowed by NTU.
- **Native mail** is optional and signs in separately. A username or NTU email address and password go directly to NTU’s mail servers over TLS. For student ID accounts this is msa.ntu.edu.tw, and for name-based accounts it is ccms.ntu.edu.tw, both on port 995. Outgoing mail uses smtps.ntu.edu.tw on port 465. The app keeps the login and messages in memory for that session only. Use the university page if your account requires another sign-in method.
- Native mail fetches headers 15 at a time. Tap a message to preview text up to 6 MB per message, search the loaded messages, reply or turn a subject into a task. A reply uses the address shown for Reply. Review the recipient before sending. The app never deletes server messages. Read indicators and unsent drafts last for the session. SMTP does not create a Sent copy. Use **Webmail** for complete messages, mail folders, attachments and rich text.
- Use **Mail → … → Sign out of native mail** to clear just the in-memory mailbox. It also expires after ten minutes in the background. **Profile → Settings → Clear sign-ins** clears native mail and this app’s web sessions together. Use each site’s own logout to end its server-side session. Saved planner entries remain.
- Choosing a file uses Android’s document picker. A supported same-origin attachment download uses your session for that single HTTPS request. Files over 100 MB, redirected downloads, third-party sites and browser-specific flows may be unavailable. No web sign-in data goes into planner backups.

NTU’s account guide is at https://ntumail.cc.ntu.edu.tw/ntumailfaq/ and the Android mail instructions are at https://ntumail.cc.ntu.edu.tw/ntumailfaq/pdf/WMAG1200EP-20220804.pdf

## Planner and backups

On a new installation the planner starts empty. If you see sample classes, tap the profile picture and choose **Use personal planner**. Signing in opens your live university account, while the offline planner stays separate. There is no automatic background sync.

- From an open COOL course or assignment, tap **…** and choose **Save this course** or **Add to tasks**. Review the suggested title and enter any deadline before saving.
- To import events and deadlines, choose **Import COOL calendar**. If Calendar Feed is available, tap its private .ics link or paste it into **Use a private feed link**. The app previews the data for your approval and does not store the subscription URL. You can also select an .ics file. Reimport to refresh matching events while keeping notes and completion marks.
- Before uninstalling, clearing app data or switching devices, choose **Profile → Settings → Planner backup → Download backup** in your personal planner. A backup contains private notes and grades. Store it privately. **Restore backup** replaces the personal planner after you review the item counts. The Android and web editions have separate storage and can exchange these backups.
- For upgrades from 1.0, open **Settings → Open the 1.0 planner** if available, download a backup and restore it in the new planner. This optional legacy screen requires WebView.

## 安裝與登入

1. 在 Android 8.0 以上的裝置開啟 **NTU-COOL.apk**，點選「安裝」或「更新」。請直接更新以保留原有資料。若系統要求授權，可暫時允許目前的檔案管理員安裝應用程式。
2. 在首頁點選 **NTU COOL** 即可在 App 內進入臺大單一登入頁面。點選 **NTU Webmail** 即可開啟臺大網頁信箱。可使用上方頁籤切換服務，按「×」返回計畫。兩項服務可能需要分別登入。校方網頁需要最新的 Android System WebView，App 不會另開瀏覽器登入。若網頁意外關閉，可在提示畫面重新開啟。App 不會自動重送表單或信件。
3. 點選 **信箱 → 信箱類型** 可切換學號信箱、醫院員工與非學號校友信箱，或 Exchange。學號與非學號的 Webmail 帳號也可選擇 **登入原生信箱**。Exchange 請在 App 內使用網頁信箱。
4. 點選右上角頭像可以切換語言、開啟個人計畫或設定。此為非官方 App，請在校方登入頁確認網域。校方決定驗證方式與登入效期，請勿向他人提供密碼或驗證碼。

原生信箱透過 TLS 直接連到臺大 POP3S 與 SMTPS 伺服器，與網頁登入分開。登入資料、郵件及草稿只在本次使用期間保留於記憶體。原生信箱不會刪除伺服器的郵件，也不會保留寄件備份。每次讀取 15 封信件的標頭，點選後可預覽 6 MB 以內的信件文字。資料夾、完整內容、附件及大信件請使用網頁信箱。寄信前請確認收件人。原生信箱在背景停留 10 分鐘後自動登出。使用 **頭像 → 設定 → 清除登入紀錄** 可清除 App 內的網站與信箱登入狀態，個人計畫會保留。

個人計畫可離線使用，與校方資料分開儲存。開啟 COOL 課程或作業後，可從「…」加入個人計畫。選擇「匯入 COOL 行事曆」即可使用 .ics 檔案或私人連結預覽行事曆，再確認匯入。App 不會保留訂閱連結或在背景自動同步。移除 App 或更換手機前，請至「設定 → 計畫備份」下載並妥善保管備份檔。備份可能包含私人筆記與成績。若從 1.0 版更新，可先開啟「設定 → 開啟 1.0 版計畫」下載舊版備份，再回到新版還原。

## Build and verify

The app ID is `app.ntucool.companion`. Version 1.2.2 (code 5) targets Android 16 (API 36) with a minimum of API 26. The launcher is StudentActivity. It uses standard Android views and the Android document picker, with no ABI-specific libraries, storage permissions or companion server. The non-exported CampusActivity hosts NTU pages in a separate process. On Android 9 and newer it uses a dedicated WebView data directory. The non-exported PlannerActivity is retained for upgrades from 1.0 so students can retrieve a backup from the original WebView storage.

Calendar imports support up to 2 MB and 2,000 items. Weekly, daily and common monthly and annual repeats are expanded across the past year and next two years. Unsupported entries are reported at preview. The JSON backup limit is 16 MB. Time-zone identifiers use the device IANA database. The native UI uses the same sample courses, campus image, icons and covers as the web edition. The included DM Sans TTF is the Latin variable-weight file from @fontsource-variable/dm-sans, decompressed with fontTools. Its license accompanies the font.

Use Node.js 24 with npm, JDK 21, Python 3.10+, Bash 4+, curl, zip, unzip, sha256sum and an Android SDK with the Android 36 platform and build tools 36.0.0. Set `ANDROID_HOME` to the SDK directory. From the project root, run

```sh
npm ci
npm run apk
(cd release && sha256sum -c NTU-COOL.apk.sha256)
```

The initial build downloads Android JavaMail and Activation 1.6.7 from Maven Central and checks pinned SHA-256 digests. Their licenses and notices are included in Settings. You can prepopulate `NTU_MAIL_LIBS` with the two verified JARs for offline builds. The build checks signing, alignment, package identity, launch activity, API levels, permissions, archive integrity and offline resources. The resulting files are `release/NTU-COOL.apk` and `release/NTU-COOL.apk.sha256`.

On the first build, the script creates a private signing identity under `android/signing/` or an explicit `NTU_SIGNING_DIR`. Both the key and its password file are required for future releases. Keep them private, back them up securely, and leave them out of source archives. A fresh source checkout generates a different signer. Android accepts in-place updates only when the application ID and signing identity match. Increase the version code in `AndroidManifest.xml` for new releases.

Run the native calendar, date, privacy, backup and interoperability checks with `python3 android/test/check.py` using installed Android SDK sources or the SDK sources ZIP as the first argument. Run `python3 android/test/check_mail.py` with OpenSSL and keytool installed for MIME, read-only POP3S and SMTP tests against temporary loopback TLS servers. All accounts and messages in the test are synthetic. The optional Playwright Chromium test reads the packaged legacy screen directly and checks both languages, offline startup, calendar files, task notes, reload and export messaging. To install on a connected test device, use Android SDK Platform-Tools.

```sh
node android/check-assets.mjs
adb install -r release/NTU-COOL.apk
adb shell am start -W -n app.ntucool.companion/.StudentActivity
```

On the device, check that the dashboard loads offline, Back dismisses a dialog first, and the Android document picker opens for imports and exports. Reopen the app and confirm the planner retains changes.
