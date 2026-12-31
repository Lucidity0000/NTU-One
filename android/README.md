# NTU COOL Companion for Android · 1.3.1

## Get started

1. Open **NTU-COOL.apk** on Android 8.0 or later. Choose **Update** if you have an earlier copy from this project. Updating in place keeps your planner. If Android asks, temporarily allow installs from the file manager. Leave Play Protect enabled.
2. On **Home**, tap **Sign in to NTU COOL → Continue with NTU ID**. NTU handles authentication in the app. After sign-in, the app tries to load your student dashboard. If prompted, tap **Continue to courses**. To explore with fictional data, choose **Try demo** on an empty planner or **Profile → View demo**.
3. Tap any **course** for its tasks, news, grades and dates. Tap a task for its description, notes and completion status. Pull down on a connected screen to refresh, or use the circular arrow on Home. Use the arrow on a course cover to open the official page for materials or submissions.
4. Open **Mail**, choose the mailbox type, enter your student ID or account and mail password, and tap **Sign in to inbox**. Pull down for new mail. Tap **Open NTU Webmail** for folders and attachments. Exchange uses **Open Exchange**. COOL and Mail require separate sign-ins.
5. Long-press the launcher icon for **Mail**, **Tasks** or **Calendar**. To show the next task on your home screen, choose **Profile → Settings → Home screen widget**, or use the Android widget picker. Anyone who can see that home screen can see the task title and deadline. The widget shows the current planner, with demo items labeled.

This independent app requests Internet access only. The planner, dashboard, course details, calendar, inbox and composer are Android views. NTU login pages, advanced site features and Exchange use Android System WebView inside the app. Keep WebView updated. NTU controls authentication, extra verification, session duration and access to course data. No external browser is launched for sign-in.

## Your connected courses

- Choosing **Continue with NTU ID** authorizes a read-only request to NTU COOL from this device. A verified session is required. If the server permits it, the app reads your display name and account ID, active student courses, assignments, numeric scores, announcements and calendar entries. The data stays in a separate offline workspace. Use **Profile → Use personal planner** to switch back and **Return to NTU COOL** to reopen the saved courses.
- Pull down to refresh. There is no periodic network sync. Refresh keeps personal edits and does not delete older entries. Deleted or withdrawn assignments can remain locally. Deleted local items may reappear when you refresh. Check the official page for current grades and deadlines. Changes and task checkmarks are local. Submit work on the university page.
- Reads are limited to 40 active courses and five pages per assignment list, announcements list or calendar list. The app requests announcements from the last 120 days and calendar events from 30 days ago to 120 days ahead. Only published, accessible content can be displayed. A partial update means some information may be missing.
- The server may require a different authorization method or decline access. Choose **Open website only** for the regular university pages in the app. You can also import a COOL calendar into the personal planner. The native data flow was tested using synthetic Canvas responses. Live account authentication and access are unverified.

## Sign-in and privacy

- For official web sign-in, check the host above the page. COOL uses cool.ntu.edu.tw and adfs.ntu.edu.tw. Student Webmail uses webmail2.ntu.edu.tw and wmail1.cc.ntu.edu.tw. Other accounts can use webmail.ntu.edu.tw or mail.ntu.edu.tw. Do not send passwords or verification codes to anyone. The app has no JavaScript bridge into these pages. Browser cookies may persist as allowed by NTU.
- **Native mail** is optional and signs in separately. A username or NTU email address and password go directly to NTU’s mail servers over TLS. For student ID accounts this is msa.ntu.edu.tw, and for name-based accounts it is ccms.ntu.edu.tw, both on port 995. Outgoing mail uses smtps.ntu.edu.tw on port 465. The app keeps the login and messages in memory for that session only. Use the university page if your account requires another sign-in method.
- Native mail fetches headers 15 at a time. Tap a message to preview text up to 6 MB per message, search the loaded messages, reply or turn a subject into a task. A reply uses the address shown for Reply. Review the recipient before sending. The app never deletes server messages. Read indicators and unsent drafts last for the session. SMTP does not create a Sent copy. Use **Webmail** for complete messages, mail folders, attachments and rich text.
- Use **Mail → … → Sign out of native mail** to clear just the in-memory mailbox. It also expires after ten minutes in the background. **Profile → Settings → Clear sign-ins** clears native mail, the app’s web sessions and the connected COOL workspace, including offline edits. Back up those edits first. The personal planner is retained. **Clear web sign-ins** on a website screen clears only web data. Use each site’s own logout to end the server-side session.
- Choosing a file uses Android’s document picker. A supported same-origin attachment download uses your session for that single HTTPS request. Files over 100 MB, redirected downloads, third-party sites and browser-specific flows may be unavailable. No web sign-in data goes into planner backups.

NTU’s account guide is at https://ntumail.cc.ntu.edu.tw/ntumailfaq/ and the Android mail instructions are at https://ntumail.cc.ntu.edu.tw/ntumailfaq/pdf/WMAG1200EP-20220804.pdf

## Planner and backups

On a new installation the planner starts empty. If you see sample classes, tap the profile picture and choose **Use personal planner**. The personal planner, connected courses and demo use separate storage.

- From an open COOL course or assignment, tap **…** and choose **Save this course** or **Add to tasks**. Review the suggested title and enter any deadline before saving.
- To import events and deadlines, choose **Import COOL calendar**. If Calendar Feed is available, tap its private .ics link or paste it into **Use a private feed link**. The app previews the data for your approval and does not store the subscription URL. You can also select an .ics file. Reimport to refresh matching events while keeping notes and completion marks.
- Before uninstalling, clearing app data or switching devices, choose **Profile → Settings → Planner backup → Download backup** in your personal planner. A backup exports the current non-demo workspace, including private notes and grades. It excludes announcements, session credentials and mail. Store it privately. **Restore backup** replaces the personal planner after you review the item counts. It does not reconnect a university account. The Android and web editions have separate storage and can exchange these backups.
- For upgrades from 1.0, open **Settings → Open the 1.0 planner** if available, download a backup and restore it in the new planner. This optional legacy screen requires WebView.

## 安裝與登入

1. 在 Android 8.0 以上的裝置開啟 **NTU-COOL.apk**，點選「安裝」或「更新」。請直接更新以保留原有資料。
2. 在首頁選擇「登入 NTU COOL → 使用臺大帳號繼續」，在 App 內的臺大官方網頁完成登入及各項驗證。若看到「進入課程」，請點選繼續。帳號有權限時，App 會唯讀載入姓名、帳號識別碼、課程、作業、分數、公告及行事曆。實際校方帳號驗證與存取權限尚未實測。若校方不允許讀取，可改用 App 內建的官方網頁或匯入行事曆。
3. 開啟課程後，點選「待辦、公告、成績、行程」即可切換。下拉或點選首頁的更新圖示重新取得資料。課程封面右上角的箭頭可開啟校方網頁。修改與勾選完成僅保存在本機，作業仍需前往校方網頁繳交。更新不會刪除既有項目，最新資訊請以校方為準。
4. 點選「信箱」，選擇信箱類型並登入原生收件匣。學號及非學號網頁信箱可直接閱讀、搜尋、回覆與撰寫郵件。Exchange、資料夾和附件請使用 App 內的校方網頁。信箱和 COOL 需分別登入。此為非官方 App，請核對網域，勿向他人提供密碼或驗證碼。
5. 長按 App 圖示可快速開啟信箱、待辦或行事曆。可在「頭像 → 設定 → 主畫面小工具」加入下一個待辦。主畫面會顯示待辦標題及期限。

原生信箱透過 TLS 直接連到臺大 POP3S 與 SMTPS 伺服器。帳號密碼、郵件與草稿僅暫存於記憶體，登出或在背景停留 10 分鐘後清除。App 不會刪除伺服器上的郵件，亦不會儲存寄件備份。每次讀取 15 封信件的標頭，可預覽 6 MB 以內的郵件文字。寄信前請確認收件人。

連結的 COOL 資料、個人計畫與範例分開儲存，可使用頭像選單切換。更新最多讀取 40 門課程、過去 120 天的公告，以及從 30 天前到未來 120 天內的行程。「設定 → 清除登入紀錄」會登出信箱、清除 App 內的網頁登入紀錄，並移除連結的 COOL 本機資料與筆記。個人計畫仍會保留。清除前請先下載備份。備份含私人筆記與成績，請妥善保管。還原備份會取代個人計畫。匯入行事曆時可選擇 .ics 檔或個人訂閱網址，App 不保留網址。

## Build and verify

The app ID is `app.ntucool.companion`. Version 1.3.1 (code 7) targets Android 16 (API 36) with a minimum of API 26. The launcher is StudentActivity. It uses standard Android views and the Android document picker, with no ABI-specific libraries, storage permissions or companion server. The non-exported CampusActivity hosts NTU pages in a separate process. The private CoolProvider shares this process. It uses the existing app session for same-origin, read-only HTTPS GET requests to fixed COOL endpoints. It blocks redirects and passes selected fields over an internal pipe. There is no JavaScript bridge and no sign-in token in planner data. On Android 9 and newer it uses a dedicated WebView data directory. The non-exported PlannerActivity is retained for upgrades from 1.0 so students can retrieve a backup from the original WebView storage.

Calendar imports support up to 2 MB and 2,000 items. Weekly, daily and common monthly and annual repeats are expanded across the past year and next two years. Unsupported entries are reported at preview. The JSON backup limit is 16 MB. Time-zone identifiers use the device IANA database. The native UI uses the same sample courses, campus image, icons and covers as the web edition. The included DM Sans TTF is the Latin variable-weight file from @fontsource-variable/dm-sans, decompressed with fontTools. Its license accompanies the font.

Use Node.js 24 with npm, JDK 21, Python 3.10+, Bash 4+, curl, zip, unzip, sha256sum and an Android SDK with the Android 36 platform and build tools 36.0.0. Set `ANDROID_HOME` to the SDK directory. From the project root, run

```sh
npm ci
npm run apk
(cd release && sha256sum -c NTU-COOL.apk.sha256)
```

The initial build downloads Android JavaMail and Activation 1.6.7 from Maven Central and checks pinned SHA-256 digests. Their licenses and notices are included in Settings. You can prepopulate `NTU_MAIL_LIBS` with the two verified JARs for offline builds. The build checks signing, alignment, package identity, launch activity, API levels, permissions, archive integrity and offline resources. The resulting files are `release/NTU-COOL.apk` and `release/NTU-COOL.apk.sha256`.

On the first build, the script creates a private signing identity under `android/signing/` or an explicit `NTU_SIGNING_DIR`. Both the key and its password file are required for future releases. Keep them private, back them up securely, and leave them out of source archives. A fresh source checkout generates a different signer. Android accepts in-place updates only when the application ID and signing identity match. Increase the version code in `AndroidManifest.xml` for new releases.

Run the native Canvas API, refresh, calendar, date, privacy, backup and interoperability checks with `python3 android/test/check.py` using installed Android SDK sources or the SDK sources ZIP as the first argument. Run `python3 android/test/check_mail.py` with OpenSSL and keytool installed for MIME, read-only POP3S and SMTP tests against temporary loopback TLS servers. All accounts and messages in the test are synthetic. The optional Playwright Chromium test reads the packaged legacy screen directly and checks both languages, offline startup, calendar files, task notes, reload and export messaging. To install on a connected test device, use Android SDK Platform-Tools.

```sh
node android/check-assets.mjs
adb install -r release/NTU-COOL.apk
adb shell am start -W -n app.ntucool.companion/.StudentActivity
```

On the device, check that the dashboard loads offline, Back dismisses a dialog first, and the Android document picker opens for imports and exports. Reopen the app and confirm the planner retains changes.
