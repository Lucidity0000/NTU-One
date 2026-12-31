# NTU COOL Companion for Android · 1.7.0

## Get started

1. Open **NTU-COOL.apk** on Android 8.0 or later. Choose **Update** if you have an earlier copy from this project. Updating in place keeps your planner. If Android asks, temporarily allow installs from the file manager. Leave Play Protect enabled.
2. On **Home**, tap **Sign in to NTU COOL → Use one NTU login**. Enter your NTU ID without @ntu.edu.tw and your password. Select **Native Mail** and **myNTU**, then tap **Save and sign in**. If you prefer to enter your details on NTU’s page for this session, choose **Continue with NTU ID** instead. For fictional data, tap **Try demo** on an empty planner or **Profile → View demo**.
3. Tap any **course** for its tasks, news, grades and dates. Tap a task for its description, notes and completion status. Pull down on a connected screen to refresh, or use the circular arrow on Home. Use the arrow on a course cover to open the official page for materials or submissions.
4. Open **Mail**. With shared sign-in, your native inbox connects when you open it. If you use another mailbox, select its type and sign in separately. Pull down for new mail. The **Open NTU Webmail** page for attachments and folders and **Open Exchange** have separate web sessions.
5. Long-press the launcher icon for **Mail**, **Tasks**, **Calendar** or **myNTU**. To show the next task on your home screen, choose **Profile → Settings → Home screen widget**, or use the Android widget picker. Anyone who can see that home screen can see the task title and deadline. The widget shows the current planner, with demo items labeled.

This independent app requests Internet access only. The planner, dashboard, course details, calendar, inbox and composer are Android views. The official myNTU services, NTU login pages, advanced site features and Exchange use Android System WebView inside the app. Keep WebView updated. NTU controls authentication, extra verification, session duration and access to course data. No external browser is launched for sign-in.

## Home and myNTU

Tap the date on Home to open the calendar. The line below the date counts today's scheduled events and open tasks due in the seven days starting today.

- **Home → myNTU** opens the service list. Choose **Open myNTU** for the portal, or select a service such as course search, grades and rank, student leave, student records, ePortfolio, the academic calendar, events or campus news.
- **myNTU → Customize** lets you pin services with the stars and reorder them with the arrows. Set **Home shortcut opens** to the list, portal or a specific service. Long-press the myNTU button on Home to customize it even when the shortcut opens a service directly.
- **Profile → Settings → myNTU** lets you show or hide the Home button, choose the website language and reset preferences. Choices save immediately on this device. **Profile → myNTU** always opens the list. Language selection applies to services offering both languages.
- The portal and supported websites open inside the app. With myNTU auto-login enabled, the portal, Grades & rank, Student records, Student leave and ePortfolio use the saved login when NTU requests it. Public services open directly. Use the in-app shortcuts menu to switch services.
- The app supports the portal and eight listed services. myNTU sign-in can use web2.cc.ntu.edu.tw. Other destinations, file uploads and downloads on myNTU are unavailable in this version.

## Grades by course

1. Choose **Home → Grades** or **Profile → More tools → Grades**. Select a course to see its individual results. You can also open a course and tap **Grades**.
2. **Recorded points** divides the sum of recorded scores by the sum of their possible points for that course. Only numeric grades with positive possible points count. Scores marked as excluded stay visible. Ungraded work contributes nothing to either sum. Lowest and highest refer to the percentages on individual included items.
3. The app shows **Current grade on COOL** separately when released by NTU. This can differ from your recorded points because of course weights, dropped scores and local edits. Check the official page for the grade used by your instructor.
4. Tap an assignment score for its published class mean, median, quartiles and range when available. The chart marks your score in blue. A course can hide some or all statistics. Only aggregate values and your own grades are requested. Local edits do not change COOL. To see sample figures, choose **Try demo** on an empty planner and open **Grades → Data Structures → HW 2**.

## One NTU login

**Profile → Settings → Auto-login** manages the login on this phone. Use only a private phone. Anyone who can unlock it could access the enabled services.

- **Already saved a COOL login in 1.6.0?** Choose **Use for all three** to reuse it without entering your password. The upgrade preserves existing permissions. If you have a separate Mail login, confirm its replacement only if you want to switch. Replacement clears the local inbox and unsent drafts.
- **Already connected without a saved COOL login?** Choose **Use one NTU login**. Enter the same NTU ID as the connected planner. If COOL is still signed in, tap **Save on this phone**. NTU checks those details the next time it needs a password. If Mail already has an independent login, select **Native Mail** explicitly to switch to shared credentials.
- **New connection** starts with the in-app COOL sign-in. The app checks your COOL account before enabling the shared record. Initial enrollment is discarded if canceled or unsuccessful. A valid NTU session can skip the password step.
- **NTU COOL** refreshes the connected planner on startup and after ten minutes away. A refresh that detects an expired session can sign in once in the foreground on adfs.ntu.edu.tw. Tap the Home refresh icon to resume if you closed the sign-in screen.
- **Native Mail** uses the selected student ID or name-based mailbox when you open the inbox. Switching providers or signing out revokes Mail access to the shared login. If you prefer independent credentials, leave this option off and use the Mail-only form. The separate Webmail site for folders and attachments and Exchange can require their own sign-in.
- **myNTU** signs in on the official web2.cc.ntu.edu.tw form when you open a supported service from the native directory or shortcuts. The app tries once per selected visit. The portal keeps its own session.
- **Extra verification** is controlled by NTU. If it requests a code, changes its sign-in page or rejects the password, follow the prompt in the app. The app stops automatic entry when you interact with the sign-in page or leave it. A rejected login can turn off that service to avoid repeated attempts.
- **Turn off a service** using its switch. Turning off the last one or choosing **Forget NTU login** removes the encrypted login and keeps saved courses. Existing web sessions can remain active. To change the password, forget the login, then set it up again.

## Your connected courses

- Connecting COOL using either sign-in option authorizes a read-only request to NTU COOL from this device. A verified session is required. If the server permits it, the app reads your display name and account ID, active student courses, assignments, numeric scores, announcements and calendar entries. The data stays in a separate offline workspace. Use **Profile → Use personal planner** to switch back and **Return to NTU COOL** to reopen the saved courses.
- Pull down to refresh at any time. There is no periodic background sync. Refresh keeps personal edits. An untouched synced grade can disappear if COOL withdraws the score. Deleted or withdrawn assignments can remain locally. Deleted local items may reappear when you refresh. Check the official page for current grades and deadlines. Changes and task checkmarks are local. Submit work on the university page.
- Reads are limited to 40 active courses and five pages per assignment list, announcements list or calendar list. The app requests announcements from the last 120 days and calendar events from 30 days ago to 120 days ahead. Only published, accessible content can be displayed. A partial update means some information may be missing.
- The server may require a different authorization method or decline access. Choose **Open website only** for the regular university pages in the app. You can also import a COOL calendar into the personal planner. The native data flow was tested using synthetic Canvas responses. Live account authentication and access are unverified.

## Sign-in and privacy

- For official web sign-in, check the host above the page. COOL uses cool.ntu.edu.tw and adfs.ntu.edu.tw. Student Webmail uses webmail2.ntu.edu.tw and wmail1.cc.ntu.edu.tw. Other accounts can use webmail.ntu.edu.tw or mail.ntu.edu.tw. Do not send passwords or verification codes to anyone. For saved sign-in, the app checks the HTTPS address, the university’s form and its destination before passing the login through a one-use message channel to the official NTU page. The app does not collect passwords entered on the website. Browser cookies may persist as allowed by NTU.
- **Shared NTU login** is encrypted with AES-GCM and an Android Keystore key in private storage excluded from backups. It uses the existing COOL record format. The app sends a saved password only to the selected NTU services. It does not save verification codes or copy browser logins. A separate, optional Mail-only login uses its own key.
- **Native mail** uses the shared NTU login or a separate Mail login. A username or NTU email address and password go directly to NTU’s mail servers over TLS. For student ID accounts this is msa.ntu.edu.tw, and for name-based accounts it is ccms.ntu.edu.tw, both on port 995. Outgoing mail uses smtps.ntu.edu.tw on port 465. Messages stay in memory. Credentials stay in memory unless you opt in to saving your login. Use the university page if your account requires another sign-in method.
- Native mail fetches headers 15 at a time. Tap a message to preview text up to 6 MB per message, search the loaded messages, reply or turn a subject into a task. A reply uses the address shown for Reply. Review the recipient before sending. The app never deletes server messages. Read indicators and unsent drafts last for the session. SMTP does not create a Sent copy. Use **Webmail** for complete messages, mail folders, attachments and rich text.
- **Mail → … → Sign out of native mail** disconnects Mail and turns off its saved sign-in. After ten minutes in the background, the in-memory mailbox and drafts expire. **Clear web sign-ins** removes website sessions and disables COOL and myNTU auto-login. It leaves native Mail and saved courses intact. **Profile → Settings → Clear sign-ins** removes saved logins, clears native mail, website sessions and the connected COOL workspace, including offline edits. Back up those edits first. The personal planner is retained. Use each site’s own logout to end its server-side session.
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
2. 在首頁點選「登入 NTU COOL → 使用同一組臺大帳密」，輸入不含 @ntu.edu.tw 的臺大帳號及密碼，勾選「原生信箱」和「myNTU」，再點「儲存並登入」。也可以選擇「使用臺大帳號繼續」，直接在校方頁面登入，不在 App 儲存密碼。若校方允許，App 會唯讀載入姓名、帳號識別碼、課程、作業、分數、公告及行事曆。尚未使用真實帳號驗證 App 內的登入流程。
3. 開啟課程後，點選「待辦、公告、成績、行程」即可切換。下拉或點選首頁的更新圖示重新取得資料。課程封面右上角的箭頭可開啟校方網頁。修改與勾選完成僅保存在本機，作業仍需前往校方網頁繳交。校方撤回分數時，未經本機修改的同步成績也會移除。最新資訊請以校方為準。
4. 開啟「信箱」時會以共用帳密連線至原生收件匣。也可選擇其他信箱類型並個別登入。Exchange、資料夾和附件請使用 App 內的網頁信箱，可能需要另外登入。此為非官方 App，請核對網域，勿向他人提供密碼或驗證碼。
5. 長按 App 圖示可快速開啟信箱、待辦、行事曆或 myNTU。可在「頭像 → 設定 → 主畫面小工具」加入下一個待辦。主畫面會顯示待辦標題及期限。

### 首頁與 myNTU

點選首頁的日期可開啟行事曆，下方顯示今日行程與含今天在內七天內到期的待辦數量。點選「myNTU」可開啟校務入口、查詢課程、成績與排名、學生請假、學籍資料、學習歷程、校曆、校園活動或公告。

在「myNTU → 自訂」點選星號加入常用服務，使用箭頭調整順序。可設定首頁捷徑直接開啟服務清單、入口網站或特定服務。長按首頁 myNTU 按鈕，或選擇「頭像 → 設定 → myNTU」，即可隱藏或重新顯示捷徑、設定網站語言或恢復預設。偏好只儲存在本機。部分網站僅提供中文。「頭像 → myNTU」隨時可開啟服務清單。

校方服務在 App 內開啟。開啟 myNTU 自動登入後，校務入口、成績與名次、學籍資料、學生請假和學習歷程需要登入時，App 會在 web2.cc.ntu.edu.tw 的校方登入頁使用共用帳密。此版本支援入口網站和列出的八項服務，不支援在 myNTU 上傳、下載檔案或前往其他網站。

### 各課程成績

點選「首頁 → 成績」再選擇課程，或直接進入課程的「成績」分頁。每門課分開計算，將已記錄項目的得分總和除以滿分總和，不加權。未評分、滿分為零或不列入計分的項目不計入。單項最高與最低分以百分比顯示。若校方有公布，另列「COOL 目前成績」，可能因配分、權重或本機修改而不同。請以校方公布的成績為準。

點選單項成績，可查看校方公布的班級平均、中位數、上下四分位數及最高與最低分。僅顯示可取得的統計資料，圖中藍點表示你的分數。編輯本機成績不會更改校方紀錄。

### 共用臺大帳密

請僅在私人手機上使用。能解鎖手機的人也可能存取你開啟的服務。

- 在「頭像 → 設定 → 自動登入」管理三項服務。從 1.6.0 更新後不會自動擴大原有授權。若已儲存 COOL 帳密，選擇「三項服務皆使用此帳密」即可沿用。若另有信箱登入，確認取代時會清除本機收件匣及草稿。
- 已連結但未儲存帳密時，請點「使用同一組臺大帳密」，輸入同一帳號。登入仍有效時可選「儲存在此手機」，校方下次要求密碼時才會驗證。首次連結需先確認 COOL 帳號，取消或失敗會清除暫存帳密。
- 共用帳密以 AES-GCM 和 Android Keystore 金鑰加密，僅儲存於本機，排除在備份之外。App 不會從瀏覽器取得密碼，也不儲存驗證碼。
- 開啟已連結的課程或離開十分鐘後返回時，會嘗試更新 COOL。登入過期時會在前景透過 adfs.ntu.edu.tw 登入。信箱在開啟時才連線。myNTU 則在開啟支援的服務時登入。
- 校方要求額外驗證、登入表單變更或密碼遭拒時，請在 App 內依提示操作。各項服務可分別關閉。關閉最後一項或選擇「刪除臺大帳密」會移除共用帳密，保留已儲存的課程。清除網頁登入會停用 COOL 與 myNTU，保留原生信箱正在使用的帳密。

原生信箱透過 TLS 直接連到臺大 POP3S 與 SMTPS 伺服器。未開啟自動登入時，帳密僅暫存於記憶體。登出或在背景停留 10 分鐘後會清除記憶體中的帳密、郵件與草稿。App 不會刪除伺服器上的郵件，亦不會儲存寄件備份。每次讀取 15 封信件的標頭，可預覽 6 MB 以內的郵件文字。寄信前請確認收件人。

連結的 COOL 資料、個人計畫與範例分開儲存，可使用頭像選單切換。更新最多讀取 40 門課程、過去 120 天的公告，以及從 30 天前到未來 120 天內的行程。「設定 → 清除登入紀錄」會移除兩組已儲存帳密，登出信箱、清除 App 內的網頁登入紀錄，並移除連結的 COOL 本機資料與筆記。個人計畫仍會保留。清除前請先下載備份。備份含私人筆記與成績，請妥善保管。還原備份會取代個人計畫。匯入行事曆時可選擇 .ics 檔或個人訂閱網址，App 不保留網址。

## Build and verify

The app ID is `app.ntucool.companion`. Version 1.7.0 (code 11) targets Android 16 (API 36) with a minimum of API 26. The launcher is StudentActivity. It uses standard Android views and the Android document picker, with no ABI-specific libraries, storage permissions or companion server. The non-exported CampusActivity hosts NTU pages in a separate process. The private CoolProvider shares this process. It uses the existing app session for same-origin, read-only HTTPS GET requests to fixed COOL endpoints. It blocks redirects and passes selected fields over an internal pipe. The optional sign-in helper uses an origin-restricted one-use WebMessagePort for a dedicated COOL or myNTU login. The two packaged scripts contain no user data. No Java object is exposed to JavaScript. The planner stores no passwords or sign-in tokens. On Android 9 and newer it uses a dedicated WebView data directory. The non-exported PlannerActivity is retained for upgrades from 1.0 so students can retrieve a backup from the original WebView storage.

Calendar imports support up to 2 MB and 2,000 items. Weekly, daily and common monthly and annual repeats are expanded across the past year and next two years. Unsupported entries are reported at preview. The JSON backup limit is 16 MB. Time-zone identifiers use the device IANA database. The native UI shares the web edition’s sample courses, icons and covers. Only the legacy 1.0 recovery screen retains the old campus artwork. The included DM Sans TTF is the Latin variable-weight file from @fontsource-variable/dm-sans, decompressed with fontTools. Its license accompanies the font.

Use Node.js 24 with npm, JDK 21, Python 3.10+, Bash 4+, curl, zip, unzip, sha256sum and an Android SDK with the Android 36 platform and build tools 36.0.0. Set `ANDROID_HOME` to the SDK directory. From the project root, run

```sh
npm ci
npm run apk
(cd release && sha256sum -c NTU-COOL.apk.sha256)
```

The initial build downloads Android JavaMail and Activation 1.6.7 from Maven Central and checks pinned SHA-256 digests. Their licenses and notices are included in Settings. You can prepopulate `NTU_MAIL_LIBS` with the two verified JARs for offline builds. The build checks signing, alignment, package identity, launch activity, API levels, permissions, archive integrity and offline resources. The resulting files are `release/NTU-COOL.apk` and `release/NTU-COOL.apk.sha256`.

On the first build, the script creates a private signing identity under `android/signing/` or an explicit `NTU_SIGNING_DIR`. Both the key and its password file are required for future releases. Keep them private, back them up securely, and leave them out of source archives. A fresh source checkout generates a different signer. Android accepts in-place updates only when the application ID and signing identity match. Increase the version code in `AndroidManifest.xml` for new releases.

Run the myNTU, grade statistics, automatic sign-in, native Canvas API, refresh, calendar, date, privacy, backup and interoperability checks with `python3 android/test/check.py` using installed Android SDK sources or the SDK sources ZIP as the first argument. Run `python3 android/test/check_mail.py` with OpenSSL and keytool installed for MIME, read-only POP3S and SMTP tests against temporary loopback TLS servers. All accounts and messages in the test are synthetic. Run `node android/test/check_cool_form.mjs` and `node android/test/check_myntu_form.mjs` for offline Chromium checks of the login form, origin, form changes and duplicate messages. The optional Playwright Chromium test reads the packaged legacy screen directly and checks both languages, offline startup, calendar files, task notes, reload and export messaging. To install on a connected test device, use Android SDK Platform-Tools.

```sh
node android/check-assets.mjs
adb install -r release/NTU-COOL.apk
adb shell am start -W -n app.ntucool.companion/.StudentActivity
```

For a separate Android Keystore test on a disposable emulator, use the commands below. The test package uses fictional credentials, a temporary signing identity and no network permissions. A successful run reports `vault=PASS`, `savedMail=PASS` and `coolVault=PASS`.

```sh
python3 android/test/build_vault_test.py /tmp/vault-check.apk
adb install --no-incremental /tmp/vault-check.apk
adb shell am instrument -w app.ntucool.vaultcheck/app.ntucool.companion.MailVaultTest
adb uninstall app.ntucool.vaultcheck
```

On the device, check that the dashboard loads offline, Back dismisses a dialog first, and the Android document picker opens for imports and exports. Reopen the app and confirm the planner retains changes.
