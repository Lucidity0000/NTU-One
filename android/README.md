# NTU One for Android

This guide covers the current source. Continuous PDF scrolling, PDF search, mail previews, homework submission and course downloads are available in source builds made after version 2.0.2.

NTU One is the new name of NTU COOL Companion on Android. Install over the previous version to keep your data.

## Get started

1. Open **NTU-One.apk** on Android 8.0 or later. Choose **Update** if you have an earlier copy from this project. Updating in place keeps your planner. If Android asks, temporarily allow installs from the file manager. Leave Play Protect enabled.
2. On **Home**, tap **Sign in to NTU COOL → Use one NTU login**. Enter your NTU ID without @ntu.edu.tw and your password. Select **Native Mail**, **Sync Student Webmail folders** and **myNTU**, then tap **Save and sign in**. If you prefer to enter your details on NTU’s page for this session, choose **Continue with NTU ID** instead. For fictional data, tap **Try demo** on an empty planner or **Profile → View demo**.
3. Tap any **course** for its tasks, news, grades and dates. Tap a task for its description, notes and completion status. Pull down on a connected screen to refresh, or use the circular arrow on Home. Choose **Course info**, **Content** or **Discussions** for class materials and conversations. The arrow on the course cover opens the official class page inside the app.
4. Open **Mail** to connect your inbox using the shared login. For another mailbox, select its type and sign in separately. Tap **Inbox ▾** for folders and **Sync all** for a fresh server list. Open a message and tap a filename to preview it or **Save a copy**. Use **Save to Drafts** in the composer to keep your message.
5. Long-press the launcher icon for **Mail**, **Tasks**, **Calendar** or **myNTU**. To show the next task on your home screen, choose **Profile → Settings → Home screen widget**, or use the Android widget picker. Anyone who can see that home screen can see the task title and deadline. The widget shows the current planner, with demo items labeled.

This independent app requests Internet access only. The planner, dashboard, course details, calendar, inbox, composer, myNTU directory and academic record views use native Android controls. The app uses Android System WebView for university authentication, other myNTU websites, server Webmail and Exchange. A background renderer can also read interactive academic records. Keep WebView updated. NTU controls authentication, extra verification, session duration and access to course data. No external browser is launched for sign-in.

## Choose your starting page

Long-press any bottom tab or open **Profile → Settings → Bottom bar & start page**. Tap a page name to select the starting page, use the arrows to reorder and tap × to make room for another page. Keep one to five of Home, Courses, Tasks, Calendar, Mail, Grades, News, myNTU, More or Settings. Save to apply. The NTU logo returns to the starting page. Long-press the logo or open **Profile → All pages** for hidden pages. Launcher shortcuts and the widget can open another page directly.

## Home and myNTU

Tap the date on Home to open the calendar. The line below the date counts today's scheduled events and open tasks due in the seven days starting today.

- **Home → myNTU → Course catalog** opens NTU Course Neo at https://course.ntu.edu.tw/. Existing Course catalog shortcuts now point there. Choose **Classic catalog** for the earlier nol.ntu.edu.tw site. A second classic server is available as **Course catalog 2** in the directory.
- **Add or remove services** searches 229 items by name, category or site. English and Traditional Chinese searches work in either language. Check the items you want. The **Added** filter shows your list. Removing a shortcut clears its star and resets Home to the list if needed. Removing every item is allowed. These choices only affect this app.
- **Customize** lets you pin services with the stars and reorder favorites with the arrows. Set **Home shortcut opens** to the list, portal or a specific service. Long-press the myNTU button on Home to customize it when the shortcut opens a service directly.
- **Profile → Settings → myNTU** lets you show or hide the Home button, choose the website language and reset preferences. Changes save immediately on this device. **Profile → myNTU** always opens the list.
- The bundled directory includes the ten public categories from myNTU, highlights, a contact shortcut and the portal itself. The published site may change, show additional account-specific links or restrict access by role. Some older sites might not support HTTPS. Each directory website is limited to its listed host and supported NTU sign-in pages. External redirects, downloads and uploads within myNTU can be unavailable.

## University grades and ePortfolio

Select **myNTU → Grades & rank** or **myNTU → ePortfolio**. Each opens directly in its own Android screen. The app can reuse your myNTU session and your saved myNTU login. If prompted, choose **Use one NTU login** or **Continue to NTU sign-in**. The university sign-in form can appear for authentication. The report itself stays in Android controls.

- With **Profile → Settings → Auto-login → myNTU** on, the app waits for NTU’s official form to become visible and focused. It recognizes the mobile iNTU form used by Grades & rank as well as the desktop form. The saved login is used once. Typing or touching the sign-in screen cancels automatic entry. NTU may still request verification.
- **Grades & rank** shows recognized semester records, course grades, credits, GPA and rank as published. **Terms and reports** appears when the page offers supported filters or report links. Blank and pending grades are marked **Unavailable**. A recorded zero still counts. When your connected planner has courses missing from the current NTU report, they appear separately for checking local estimates. Name and code matching can miss a renamed class or a different semester. Estimates never replace official grades.
- **ePortfolio** displays supported profile, learning, credit and activity records. Use **Portfolio sections** to follow links offered by the site.
- Tap a row for details. Use the refresh arrow to reload the overview. If no supported report is available, the app shows a native status and retry screen. This read-only view holds records in memory during the visit and excludes them from planner backups.
- For fictional records, choose **Try demo → myNTU**. The live record layouts and automatic catalog sign-in have not been verified with a real account in the APK.

## Grades by course

1. Choose **Home → Grades** or **Profile → More tools → Grades**. Select a course to see its individual results. You can also open a course and tap **Grades**.
2. **Recorded points** divides the sum of recorded scores by the sum of their possible points for that course. Only numeric grades with positive possible points count. Scores marked as excluded stay visible. Ungraded work contributes nothing to either sum. Lowest and highest refer to the percentages on individual included items.
3. The app shows **Current grade on COOL** separately when released by NTU. This can differ from your recorded points because of course weights, dropped scores and local edits. Check the official page for the grade used by your instructor.
4. Tap an assignment score for its published class mean, median, quartiles and range when available. The chart marks your score in blue. A course can hide some or all statistics. Only aggregate values and your own grades are requested. Local edits do not change COOL. To see sample figures, choose **Try demo** on an empty planner and open **Grades → Data Structures → HW 2**.

### Refresh a single course

Open **Courses → Natural Language Processing → Grades** or select a connected course under **Grades**. The app checks that course directly, even when the planner’s last full update is recent. Tap **Refresh grades** or pull down to check again immediately. The course screen shows how many published scores COOL returned. A refresh keeps your custom entries and weighting. The official **myNTU → Grades & rank** report is separate from COOL assignment scores.

The app checks your assignments, categories, submissions and the course’s Grades page. It can match a student submission to a different assignment ID and recover items omitted from a list. If the authenticated page initially has no scores, it can also check rows displayed by the page after its scripts load. It filters out other students’ records, hidden marks and what-if scores. Some university page layouts or course tools may still be unsupported.

### Plan a grade

- Open a course’s **Grades → Categories & weights** to add categories or adjust the shares imported from COOL. Use the add control in the gradebook for custom entries. Tap any item and choose **Adjust weight & estimate** to assign a category, weight or a what-if score. Changes apply to this course on this device.
- Percentages on both categories and items refer to the **whole final grade**. An item set to 20 in a 60% category uses 20 percentage points, leaving 40 for that category’s other items. Blank weights split the remainder by points possible. A zero weight excludes the work from the estimate. If the syllabus drops items and COOL leaves them unmarked, exclude them yourself.
- **Earned toward final** shows your accumulated contribution. An ungraded item with a known share keeps its weight. A what-if score lets you project the result until the score is released. For example, a 94% average on 60% homework earns 56.4 points. An estimated 80% on the 40% final brings the projection to 88.4%. Check for warnings about missing possible points, excess weight or unallocated shares.
- A refresh looks for grade items in assignments, assignment groups and your own submissions. If the lists are incomplete or show no scores, it can also read the student grade table. Private, withheld and inaccessible results may remain unavailable.

## One NTU login

**Profile → Settings → Auto-login** manages the login on this phone. Use only a private phone. Anyone who can unlock it could access the enabled services.

- **Updating from an earlier build?** To include server folders, enable **Student Webmail folders** for your shared student login. The update preserves your earlier sign-in choices. If myNTU is already enabled, the catalogs and supported services use that same login. No new password setup is needed.
- **Already saved a COOL login in 1.6.0?** Choose **Use for all three** to reuse it without entering your password. If you have a separate Mail login, confirm its replacement only if you want to switch. Replacement clears the inbox view and any unsaved edits. Saved folders stay with the original account.
- **Already connected without a saved COOL login?** Choose **Use one NTU login**. Enter the same NTU ID as the connected planner. If COOL is still signed in, tap **Save on this phone**. NTU checks those details the next time it needs a password. If Mail already has an independent login, select **Native Mail** explicitly to switch to shared credentials.
- **New connection** starts with the in-app COOL sign-in. The app checks your COOL account before enabling the shared record. Initial enrollment is discarded if canceled or unsuccessful. A valid NTU session can skip the password step.
- **NTU COOL** refreshes the connected planner on startup and after ten minutes away using the current session. If the session expires, the app keeps your saved courses and shows a status. Tap **Refresh → Sign in with NTU ID** to reconnect, or choose **Sign in** when a course needs it. Refreshing alone never opens a sign-in website.
- **Native Mail** uses the selected student ID or name-based mailbox when you open the inbox. Switching providers or signing out revokes Mail access to the shared login. If you prefer independent credentials, leave this option off and use the Mail-only form. The separate **Student Webmail folders** option refreshes folders alongside your inbox and can fill the official student Webmail form when you choose to sign in. Other providers and Exchange can require their own sign-in.
- **myNTU** covers the portal, course catalogs and supported university services. Opening a catalog uses its official login entry when enabled. University links that redirect to the recognized NTU ID form can sign in automatically. The app tries once per selected visit. Only the verified web2.cc.ntu.edu.tw form or the supported adfs.ntu.edu.tw sign-in can receive the password. Other sites may reuse an existing session or require their own sign-in. The app never fills a password into an individual catalog or third-party website.
- **Extra verification** is controlled by NTU. If it requests a code, changes its sign-in page or rejects the password, follow the prompt in the app. The app stops automatic entry when you interact with the sign-in page or leave it. A rejected login can turn off that service to avoid repeated attempts.
- **Turn off a service** using its switch. Turning off the last one or choosing **Forget NTU login** removes the encrypted login and keeps saved courses. Existing web sessions can remain active. To change the password, forget the login, then set it up again.

## Your connected courses

- Connecting COOL using either sign-in option authorizes a read-only request to NTU COOL from this device. A verified session is required. If the server permits it, the app reads your display name and account ID, active and recent completed student courses, assignments, numeric scores, announcements and calendar entries. The data stays in a separate offline workspace. Use **Profile → Use personal planner** to switch back and **Return to NTU COOL** to reopen the saved courses.
- Pull down to refresh at any time. There is no periodic background sync. Refresh keeps personal edits. An untouched synced grade can disappear if COOL withdraws the score. Deleted or withdrawn assignments can remain locally. Deleted local items may reappear when you refresh. Check the official page for current grades and deadlines. Planner edits and manual checkmarks stay on this device. Sync never uploads or submits homework.
- To reduce waiting, the app displays saved courses right away, reads up to three classes in parallel and reuses a complete update for 90 seconds on startup. Pull down to request a fresh update.
- Reads are limited to 40 courses in total and five pages per assignment list, announcements list or calendar list. The app requests announcements from the last 120 days and calendar events from 30 days ago to 120 days ahead. Only published, accessible content can be displayed. A partial update means some information may be missing.
- The server may require a different authorization method or decline access. Choose **Open website only** for the regular university pages in the app. You can also import a COOL calendar into the personal planner. The native data flow was tested using synthetic Canvas responses. Live account authentication and access are unverified.

### Homework

1. Open a synced assignment in **Tasks → Submit or review work**, or select an assignment under **Course → Content → Modules**. Check the deadline, instructions and any existing submission. Times use Taipei time.
2. Choose an option the instructor accepts. For **Files**, select one or more documents in Android’s picker. Check names, sizes and extensions. The app accepts up to 10 nonempty files with distinct names, at most 100 MiB each and 200 MiB combined. COOL can impose smaller limits. **Text** accepts plain text and **Link** accepts an HTTP or HTTPS address.
3. Tap **Review submission**. Check the course, assignment, account, attempt and entire selection. Only the selected method is sent. A new attempt does not carry over earlier files. For group assignments, this submission may apply to your whole group.
4. Tap **Submit to COOL** once. Wait for the receipt with the attempt number and time. The app checks the recorded attempt before marking a task complete. If a connection breaks and the result is uncertain, use **Check submission** and inspect the latest attempt before trying again. The app never automatically resends your work.
5. Tap a submitted filename to preview it or use its download icon. **Earlier attempts** shows history when COOL returns it. Use **Open assignment in COOL** for quizzes, external tools, required pledges or providers that need their own submission process.

Choosing files and reviewing the form keep your work on this device. Unsaved drafts are cleared on exit or process loss. Uploads begin only after confirmation. If you cancel or lose connectivity, COOL may retain files that already uploaded. The app uses HTTPS on `cool.ntu.edu.tw` and blocks transfers to other hosts. The planner backup excludes these drafts, files and receipts. Keep your originals until you have checked the receipt.

For offline practice, choose **Try demo**. Open a sample task and select **Practice with a sample proposal**. This opens a separate first attempt for the sample project. For a resubmission, open a sample course and select **Content → Project workshop → Project proposal → Try another attempt → Use sample PDF**. Review the example and choose **Practice submission**. Expand **Earlier attempts** to compare the two PDFs. Practice results last for that visit and never reach NTU.

### Course materials

Open **Course info** for the syllabus, **Content** for modules or files and **Discussions** to read topics and replies. Use the course’s official page inside the app to post replies or use interactive tools. Availability depends on instructor settings.

Tap the download icon beside a file to save its original contents, up to 256 MiB. This works from the file list, modules, supported links and attachments, assignment instructions and your submission history. Choose a destination in Android’s file picker. The app checks access and finishes the transfer in private storage before it asks where to save. A PDF or video already open in the viewer can be saved without downloading it again. Smaller documents and images use the same preview tools as mail attachments, up to 6 MiB. Files you save remain at the chosen destination after sign-out.

For a quick offline test, choose **Try demo**, open a sample course and select **Content → Files**. Open **Course outline.pdf** and swipe up to move straight into page two. Tap the magnifying glass and search for **Final exam** to try a direct jump. The sample video shows how grade weights work. Open **Proposal checklist.txt** and tap **Save a copy** to try a document download.

Course PDFs and PDF mail attachments share a continuous viewer. Scroll vertically, tap **Enlarge** to zoom and pan sideways, or tap **Fit to width** to return to the original scale. The page number follows your position, and the viewer keeps your place when you rotate the phone. For documents with three or more pages, drag the slider to jump to another page.

Tap **Find in PDF** to highlight matching text and jump between results with the arrows. Search uses embedded text and shows up to 2,000 matches. Scans without a text layer need OCR before they can be searched. Tap **Links on this page** to review embedded web links and addresses found in the current page’s text. Both features run locally in an isolated Android process with a read-only file descriptor. The app uses Android’s PDF search on Android 15 and newer and PdfBox-Android on Android 8 through 14.

The app can preview supported COOL PDFs up to 40 MiB and play direct MP4 or WebM files up to 160 MiB in a native viewer. Playback depends on your device’s codecs. These previews use temporary private storage. Other content can open in the signed-in COOL viewer with fullscreen video support. External players, protected media, unsupported formats and restricted redirects may be unavailable.

## Sign-in and privacy

- For official web sign-in, check the host above the page. COOL uses cool.ntu.edu.tw and adfs.ntu.edu.tw. Student Webmail uses webmail2.ntu.edu.tw and wmail1.cc.ntu.edu.tw. Other accounts can use webmail.ntu.edu.tw or mail.ntu.edu.tw. Do not send passwords or verification codes to anyone. For saved sign-in, the app checks the HTTPS address, the university’s form and its destination before passing the login through a one-use message channel to the official NTU page. The app does not collect passwords entered on the website. Browser cookies may persist as allowed by NTU.
- **Shared NTU login** is encrypted with AES-GCM and an Android Keystore key in private storage excluded from backups. It uses the existing COOL record format. The app sends a saved password only to the selected NTU services. It does not save verification codes or copy browser logins. A separate, optional Mail-only login uses its own key.
- **Native mail** uses the shared NTU login or a separate Mail login. A username or NTU email address and password go directly to NTU’s mail servers over TLS. For student ID accounts this is msa.ntu.edu.tw, and for name-based accounts it is ccms.ntu.edu.tw, both on port 995. Outgoing mail uses smtps.ntu.edu.tw on port 465. Incoming message text and previews stay in memory. For PDF attachments, Android reads a temporary private file whose name is removed before any mail data is written. Credentials stay in memory unless you opt in to saving your login. Use the university page if your account requires another sign-in method.
- **Inbox** loads up to 15 messages at a time. You can open one of the first three as soon as they appear. The remaining messages are available under **Load older messages**. Refresh reuses unchanged headers and previews when the server supplies stable message IDs. Each subject can show up to two lines of text. Search includes loaded previews (up to 160 characters), including those from local drafts and sent copies. Choose **Mail → … → Hide message previews** to hide them, exclude them from search and fetch only headers on subsequent inbox refreshes.
- **Inbox previews** use the headers and up to 32 opening lines requested from the POP server. If the server declines or the text is missing, the subject still appears. The app never requests a full message solely for a preview. Previews do not change the local read indicator.
- **Formatted preview** shows headings and emphasis in HTML messages. Tap **Show plain text** to switch back. The native reader strips scripts, forms and remote images. Links are available in both views. You can reply or turn a subject into a task. Check the displayed recipient before sending. Recently opened messages can reopen from memory until you refresh the list or sign out. Read indicators and unsaved edits last for the session.
- **Attachments** appear above the message. Tap one to zoom an image, search a PDF, or read plain text, HTML, CSV, TSV, calendar invitations and contact cards. Word (.docx) and PowerPoint (.pptx) show text. Excel (.xlsx) shows saved values from visible cells. Date cells may appear as numbers. The app never runs macros or evaluates formulas. Use **Save a copy** for the original file, including when a preview is unavailable. The native inbox supports messages up to 6 MiB and displays up to 24 attachments. Use **NTU Webmail** for larger messages or to send attachments.
- **Link preview** shows the actual destination before you leave the app. Tap a link in a message or supported attachment, including a .url or XML .webloc shortcut. Review the host and full address, then tap **Copy** or **Open link**. The latter sends the HTTPS address to Android’s app chooser. An HTTP address can only be copied. Email links show one recipient and ignore prefilled fields such as Bcc. **Compose** is available in the native mailbox. Opening a preview never sends mail or visits the linked site.
- **Drafts** stores messages you explicitly save on this phone. Reopen one and choose **Edit draft**. After the outgoing server accepts a message, the app saves a copy in **Sent** and removes the saved draft in the same operation. If the copy fails, the app warns you. Avoid resending a delivered message.
- **Junk** and **Trash** hide selected inbox messages on this phone. Restore them from the message screen. A moved inbox message still needs the original on the server to display its contents. You can also move local drafts and sent copies into Trash, then restore or permanently delete those copies.
- **On this phone** folders are encrypted per account with Android Keystore and excluded from backups. Each account has space for up to 2,000 records and 4 MB. They remain across sign-outs and are available when you reconnect the same mailbox.
- **NTU server folders** reads the recent page of each recognized Webmail folder, including Inbox, Drafts, Sent, Junk, Trash and custom folders. Use **Sync all** in the folder picker. Student ID users who enable **Student Webmail folders** can refresh automatically with the inbox. The app checks the Webmail account against the connected mailbox. You can keep reading the inbox during an automatic refresh. Manual sync shows progress inside Mail. Tap **Cancel** or use Back to stop it. Opening another message takes priority. If NTU needs a new login, tap **Sign in and retry** to open its sign-in page. The app retries the request after verifying the account. Connection failures and timeouts return you to Mail.
- **Read alerts** are on by default for unread server messages. Check **Don’t ask again** and tap **Open** to skip future prompts on this device. **Cancel** leaves your choice unchanged. Turn the warning back on under **Mail → … → Ask before opening unread mail**. This setting only controls the prompt. NTU can still mark a message as read.
- **Scope of sync** is one-way from Webmail, up to 48 folders and 48 messages per folder on the first page. Results stay in memory during the session. A preview comes from text already visible in the folder or a message you chose to open. Folder sync never opens a message just to fetch its preview. Opening a message may mark it read in Webmail. Use the official in-app view for older items and unrecognized folders or accounts.
- **Preview from Webmail** appears for recognized attachments on a message you open. Tap a file to recheck the account, folder, message and attachment before downloading it over HTTPS in the Webmail session. The app accepts a single file up to 6 MiB without following redirects. If it cannot verify or preview the file, use **Open original in Webmail**. POP only exposes the Inbox, so the encrypted on-device folders stay separate. The app does not upload drafts, move messages or delete server copies through sync.
- **Mail → … → Sign out of native mail** disconnects Mail and turns off its saved sign-in. After ten minutes in the background, the in-memory mailbox and unsaved edits expire. **Clear web sign-ins** removes website sessions and disables COOL, myNTU and Student Webmail auto-login. It leaves native Mail and saved courses intact. **Profile → Settings → Clear sign-ins** removes saved logins, deletes all local mail folders, clears website sessions and the connected COOL workspace, including offline edits. Back up those edits first. The personal planner is retained. Use each site’s own logout to end its server-side session.
- **University web pages** use Android’s document picker. A supported same-origin attachment download in this web viewer uses your session for that single HTTPS request. Files over 100 MB, redirected downloads, third-party sites and browser-specific flows may be unavailable. No web sign-in data goes into planner backups.

NTU’s account guide is at https://ntumail.cc.ntu.edu.tw/ntumailfaq/ and the Android mail instructions are at https://ntumail.cc.ntu.edu.tw/ntumailfaq/pdf/WMAG1200EP-20220804.pdf

## Planner and backups

On a new installation the planner starts empty. If you see sample classes, tap the profile picture and choose **Use personal planner**. The personal planner, connected courses and demo use separate storage.

- From an open COOL course or assignment, tap **…** and choose **Save this course** or **Add to tasks**. Review the suggested title and enter any deadline before saving.
- To import events and deadlines, choose **Import COOL calendar**. If Calendar Feed is available, tap its private .ics link or paste it into **Use a private feed link**. The app previews the data for your approval and does not store the subscription URL. You can also select an .ics file. Reimport to refresh matching events while keeping notes and completion marks.
- Before uninstalling, clearing app data or switching devices, choose **Profile → Settings → Planner backup → Download backup** in your personal planner. A backup exports the current non-demo workspace, including private notes and grades. It excludes announcements, session credentials and mail. Store it privately. **Restore backup** replaces the personal planner after you review the item counts. It does not reconnect a university account. The Android and web editions have separate storage and can exchange these backups.
- For upgrades from 1.0, open **Settings → Open the 1.0 planner** if available, download a backup and restore it in the new planner. This optional legacy screen requires WebView.

## 安裝與登入

本說明適用於目前的原始碼。已發布的 2.0.2 版尚未包含 PDF 連續捲動、文件搜尋、郵件預覽、作業繳交與教材下載功能。

1. 在 Android 8.0 以上的裝置開啟 **NTU-One.apk**，點選「安裝」或「更新」。請直接更新以保留原有資料。
2. 在首頁點選「登入 NTU COOL → 使用同一組臺大帳密」，輸入不含 @ntu.edu.tw 的臺大帳號及密碼，勾選「原生信箱」、「同步學號網頁信箱資料夾」和「myNTU」，再點「儲存並登入」。也可以選擇「使用臺大帳號繼續」，直接在校方頁面登入，不在 App 儲存密碼。若校方允許，App 會唯讀載入姓名、帳號識別碼、課程、作業、分數、公告及行事曆。尚未使用真實帳號驗證 App 內的登入流程。
3. 開啟課程後，點選「待辦、公告、成績、行程」即可切換。下拉或點選首頁的更新圖示重新取得資料。課程封面右上角的箭頭可開啟校方網頁。修改與勾選完成僅保存在本機。同步時不會上傳或繳交作業。校方撤回分數時，未經本機修改的同步成績也會移除。最新資訊請以校方為準。
4. 開啟「信箱」時會以共用帳密連線至原生收件匣。也可選擇其他信箱類型並個別登入。點選「收件匣」切換資料夾。開啟郵件後點選附件即可預覽或儲存副本。Exchange 需另行登入。此為非官方 App，請核對網域，勿向他人提供密碼或驗證碼。
5. 長按 App 圖示可快速開啟信箱、待辦、行事曆或 myNTU。可在「頭像 → 設定 → 主畫面小工具」加入下一個待辦。主畫面會顯示待辦標題及期限。

### 自訂啟動頁面

長按任一底部按鈕或開啟「頭像 → 設定 → 底部導覽列與啟動頁面」。點選名稱設定啟動頁面，使用箭頭調整順序，按 × 移除後可加入其他頁面。可保留一至五項。儲存後，點選 NTU 標誌返回啟動頁面，長按標誌或選擇「頭像 → 所有頁面」可前往隱藏的頁面。

### 繳交作業與查看紀錄

1. 從「待辦」開啟已同步的作業，點選「繳交或查看作業」，或從「課程內容」的單元開啟作業。先確認作業說明、台北時間的截止期限及既有繳交紀錄。
2. 依教師開放的方式選擇「檔案」、「文字」或「網址」。檔案須符合副檔名限制，不可空白或同名。一次最多 10 個，每個上限 100 MiB，總計上限 200 MiB。校方可能另有限制。網址須使用 HTTP 或 HTTPS。
3. 點選「檢查繳交內容」，確認課程、作業、帳號、次數與內容。只會送出目前選擇的方式。再次繳交時，請重新附上這一次要交的所有檔案。小組作業可能代表全組繳交。
4. 點選「確認繳交至 COOL」後，等候校方確認並核對繳交時間及次數。若結果不明，請先點選「查看繳交狀態」核對最新紀錄，避免重複繳交。App 不會自動重送。
5. 點選檔名可預覽，點選右側下載圖示可儲存副本。展開「歷次繳交紀錄」可查看 COOL 提供的舊版本。測驗、外部工具、需同意聲明或使用外部儲存服務的作業，請點選「在 COOL 開啟作業」。

選取檔案和檢查內容時不會上傳。草稿會在離開或程序結束後清除。確認繳交後才會開始上傳，若中途取消或斷線，校方可能保留已上傳的檔案。App 僅透過 HTTPS 與 cool.ntu.edu.tw 傳輸作業，草稿、檔案及繳交紀錄不會存入計畫備份。請保留原始檔，直到確認繳交成功。

若要離線練習，可從範例待辦選擇「練習繳交範例提案」，或開啟範例課程的「課程內容 → 專題工作坊 → 專題提案 → 再練習一次 → 使用範例 PDF」。檢查內容後點選「模擬繳交」，再展開「歷次繳交紀錄」比較兩份 PDF。練習紀錄僅保留至離開課程，不會傳送至臺大。

### 課程資訊與教材

在「課程資訊」查看授課大綱，從「課程內容」瀏覽單元與檔案，或到「討論區」閱讀主題與回覆。支援在 App 內預覽同站 PDF（最多 40 MiB）與播放 MP4、WebM（最多 160 MiB）。影片格式須為裝置支援。範例課程的「課程內容 → 檔案」提供兩頁的 PDF 和無聲試算短片，可離線體驗。互動內容與回覆可使用 App 內的 COOL 頁面。部分外部播放器或受保護的檔案可能無法開啟。

點選檔名旁的下載圖示可儲存原始檔案，單檔上限 256 MiB。支援課程檔案、單元、作業說明、可辨識的附件連結及已繳交檔案。傳輸完成後，再從 Android 的文件選擇器指定儲存位置。已開啟的 PDF 或影片可以直接儲存，無須重複下載。支援的圖片和文件可在 App 內預覽，單檔上限 6 MiB。登出後，已另存的檔案仍會保留。

課程與郵件附件的 PDF 都可以上下連續捲動，目前頁碼會隨閱讀位置更新，旋轉手機時也會保留閱讀位置。點選「放大」後可左右移動，點選「符合寬度」即可恢復原本的大小。三頁以上的文件可拖曳滑桿跳頁。

點選放大鏡「搜尋 PDF」，輸入關鍵字後，符合的文字會反白顯示。用上下箭頭切換結果，最多顯示 2,000 筆。只有圖片的掃描檔需先做文字辨識。點選「本頁連結」可查看頁面中的超連結與文字網址。兩項功能均在手機的隔離程序中執行。

### 首頁與 myNTU

點選首頁的日期可開啟行事曆，下方顯示今日行程與含今天在內七天內到期的待辦數量。點選「myNTU」可開啟校務入口、查詢課程、成績與排名、學生請假、學籍資料、學習歷程、校曆、校園活動或公告。

在「myNTU → 自訂」點選星號加入常用服務，使用箭頭調整順序。可設定首頁捷徑直接開啟服務清單、入口網站或特定服務。長按首頁 myNTU 按鈕，或選擇「頭像 → 設定 → myNTU」，即可隱藏或重新顯示捷徑、設定網站語言或恢復預設。偏好只儲存在本機。部分網站僅提供中文。「頭像 → myNTU」隨時可開啟服務清單。

「臺大新課程網」預設開啟 course.ntu.edu.tw。舊版可選「原臺大課程網」。在「新增或移除服務」可搜尋 229 個項目，支援中文、英文、類別與網站查詢。勾選的項目會留在清單內。移除項目也會取消其常用標記，如果是首頁捷徑，則會回到服務清單。這些設定只影響本機 App。

校方服務在 App 內開啟。已啟用 myNTU 自動登入的使用者可直接沿用同一組帳密。課程網及支援的校務服務會嘗試透過校方登入頁自動登入。各網站不會直接取得儲存的密碼。額外驗證、部分獨立登入及外部網站仍可能需要手動操作。服務目錄來自公開資料，實際權限及內容依校方為準。部分舊網站可能不支援 HTTPS，myNTU 內的跨站連結、上傳或下載可能無法使用。

### 成績與名次及學習歷程

點選「myNTU → 成績與名次」或「學習歷程」即進入 Android 原生畫面。可沿用 myNTU 登入，必要時會顯示校方登入表單。登入後可查看校方公布且可辨識的學期、成績、GPA、排名、學分與活動紀錄，切換項目或點選列查看詳細資料。若無可讀取資料，將在原生畫面提示並提供重試。此功能僅供查閱，資料只保留在本次畫面的記憶體中，不寫入計畫或備份。可透過範例模式預覽虛構資料，尚未使用真實帳號驗證 APK 內的校務成績及學習歷程版面。

成績尚未公布的科目會標示為無可用成績。已連結的 COOL 課程如未出現在目前的校方報表中，會另外列出，點選即可查看本機試算。課名或代碼變更時可能無法正確比對。

若已開啟「頭像 → 設定 → 自動登入 → myNTU」，App 會等臺大登入表單可見並取得焦點，再使用已儲存的帳密登入一次。支援「成績與名次」導向的 iNTU 行動版表單與桌面版表單。若操作登入頁面，App 會停止自動填寫。校方仍可能要求額外驗證。

### 各課程成績

開啟「課程 → 自然語言處理 → 成績」時，App 會單獨更新該課程並顯示從 COOL 取得的成績筆數。點選「更新成績」或下拉可立即重試。若課程清單有缺漏，App 會比對個人繳交紀錄及課程成績頁面，必要時等待頁面載入後再讀取可見的項目。個人試算與其他課程不受影響。

點選「首頁 → 成績」再選擇課程，或直接進入課程的「成績」分頁。每門課分開計算，將已記錄項目的得分總和除以滿分總和，不加權。未評分、滿分為零或不列入計分的項目不計入。單項最高與最低分以百分比顯示。若校方有公布，另列「COOL 目前成績」，可能因配分、權重或本機修改而不同。請以校方公布的成績為準。

點選單項成績，可查看校方公布的班級平均、中位數、上下四分位數及最高與最低分。僅顯示可取得的統計資料，圖中藍點表示你的分數。編輯本機成績不會更改校方紀錄。

在「成績 → 類別與權重」新增類別，或在課程成績頁新增項目。點選單項的「調整權重與試算」可選擇類別、設定佔總成績比例及試算得分。類別與項目的比例均以學期總成績為準。留白時依滿分比例分配剩餘權重。未評分的項目保留原有比例，正式公布後改採實際成績。若作業佔 60% 且平均 94 分，已取得 56.4 分。佔 40% 的期末考若試算為 80 分，預估總成績為 88.4 分。試算僅儲存在本機。若校方未標示應捨棄的成績，可自行排除。

### 共用臺大帳密

請僅在私人手機上使用。能解鎖手機的人也可能存取你開啟的服務。

- 在「頭像 → 設定 → 自動登入」管理三項服務。從 1.6.0 更新後不會自動擴大原有授權。若已儲存 COOL 帳密，選擇「三項服務皆使用此帳密」即可沿用。若另有信箱登入，確認取代時會清除畫面上的收件匣及未儲存的編輯內容，已儲存的資料夾會留在原本的帳號中。
- 已連結但未儲存帳密時，請點「使用同一組臺大帳密」，輸入同一帳號。登入仍有效時可選「儲存在此手機」，校方下次要求密碼時才會驗證。首次連結需先確認 COOL 帳號，取消或失敗會清除暫存帳密。
- 共用帳密以 AES-GCM 和 Android Keystore 金鑰加密，僅儲存於本機，排除在備份之外。App 不會從瀏覽器取得密碼，也不儲存驗證碼。
- 開啟已連結的課程或離開十分鐘後返回時，會嘗試更新 COOL。登入過期會顯示提示，請點選「更新 → 使用臺大帳號登入」。同步時不會自動開啟網頁。信箱在開啟時才連線。myNTU 則在開啟支援的服務時登入。
- 校方要求額外驗證、登入表單變更或密碼遭拒時，請在 App 內依提示操作。各項服務可分別關閉。關閉最後一項或選擇「刪除臺大帳密」會移除共用帳密，保留已儲存的課程。清除網頁登入會停用 COOL、myNTU 與學號網頁信箱的自動登入，保留原生信箱正在使用的帳密。

### 原生信箱與附件

原生信箱透過 TLS 直接連到臺大 POP3S 與 SMTPS 伺服器。未開啟自動登入時，帳密僅暫存於記憶體。登出或在背景停留 10 分鐘後會清除記憶體中的帳密、郵件與未儲存的編輯內容。收件匣每次最多載入 15 封信件，前三封載入後即可優先開啟，剩餘郵件可點選「載入較早的郵件」查看。若伺服器提供固定郵件識別碼，重新整理時會沿用未變更的標頭和預覽。已開啟的郵件可從記憶體快速再開啟，重新整理清單或登出後會清除快取。App 會向 POP 伺服器請求郵件標頭及開頭最多 32 行的內容。若伺服器不支援或無法擷取文字，仍會顯示主旨。預覽不會改變本機的已讀狀態。

主旨下方最多顯示兩行預覽。搜尋範圍包含已載入的預覽文字（每封最多 160 個字元），也適用於本機草稿和寄件備份。點選「信箱 → … → 隱藏郵件預覽」後，搜尋會排除預覽文字，下次收信時只讀取郵件標頭。開啟含 HTML 的信件後，可切換純文字和排版預覽。原生閱讀畫面會保留標題及粗體等格式，不會執行指令碼或載入遠端圖片。兩種檢視方式都能預覽連結。

原生信箱可開啟 6 MiB 以內的郵件，最多顯示 24 個附件。支援圖片縮放、PDF 搜尋、純文字、HTML、CSV、TSV、行事曆邀請與聯絡人名片預覽，也能擷取 Word (.docx) 及 PowerPoint (.pptx) 內的文字。Excel (.xlsx) 只顯示可見儲存格中已儲存的值，日期可能顯示為數字，不會執行巨集或計算公式。點選「儲存副本」可選擇儲存位置。大型信件及寄送附件可使用網頁信箱。

點選郵件、附件、.url 或 XML 格式 .webloc 中的連結，可先查看實際網域和完整網址，再選擇「複製」或「開啟連結」。只有主動選擇開啟 HTTPS 連結才會交由其他應用程式處理。HTTP 連結僅供複製。郵件連結只讀取一位收件者，忽略密件副本等預填欄位。原生信箱可選擇「撰寫郵件」，不會自動寄送。

點選「收件匣」可切換「草稿、寄件備份、垃圾郵件、垃圾桶」。選擇「儲存至草稿」即可保留信件。寄信前請確認收件人。伺服器確認寄出後，會儲存本機寄件備份並移除已寄出的草稿。將收件匣的郵件移至垃圾郵件或垃圾桶只會在此手機隱藏該信件，可隨時還原。伺服器上的原信仍須保留才能讀取。每個帳號的資料夾各自加密，最多 2,000 筆、4 MB，登出後保留，不含在備份中。

自動同步時可以繼續閱讀收件匣。手動同步時，信箱上方會顯示進度，點選「取消」或返回鍵可停止同步。若開啟其他郵件，會優先載入該封信。登入過期時，點選「登入後重試」才會開啟校方登入網頁，確認帳號後會重試原本的操作。若連線失敗或逾時，會回到信箱。

開啟未讀的校方郵件前預設會先詢問。勾選「不再詢問」並點選「開啟」，可在此手機停用提示。取消不會變更設定。可在「信箱 → … → 開啟未讀郵件前先詢問」重新啟用。此設定只影響提示，校方仍可能將信件標記為已讀。

從資料夾選單點選「全部同步」，即可從校方網頁信箱讀取收件匣、草稿、寄件備份、垃圾郵件、垃圾桶和自訂資料夾。學號信箱可在「設定 → 自動登入 → 學號網頁信箱資料夾」啟用自動更新。最多讀取 48 個可辨識的資料夾，擷取各資料夾首頁最多 48 封信件的摘要，僅於本次登入期間保留。預覽文字取自資料夾清單中已有的內容，或是你主動開啟過的信件。同步時不會為了取得預覽而開啟信件。開啟信件時，校方可能將信件標為已讀。點選「從網頁信箱預覽」後，App 會重新核對帳號、資料夾、信件與附件，再透過該網頁信箱的 HTTPS 連線下載單一檔案（最多 6 MiB）。若無法驗證、檔案過大或需重新導向，請點選「在網頁信箱開啟原信」。舊信件及無法辨識的資料夾可在 App 內開啟校方信箱查看。POP 僅提供收件匣。本機資料夾與校方分開，單向同步不會上傳草稿、移動或刪除校方信件。

連結的 COOL 資料、個人計畫與範例分開儲存，可使用頭像選單切換。更新最多讀取 40 門課程、過去 120 天的公告，以及從 30 天前到未來 120 天內的行程。「設定 → 清除登入紀錄」會移除兩組已儲存帳密，登出信箱、刪除本機郵件資料夾及清除 App 內的網頁登入紀錄，並移除連結的 COOL 本機資料與筆記。個人計畫仍會保留。清除前請先下載備份。備份含私人筆記與成績，請妥善保管。還原備份會取代個人計畫。匯入行事曆時可選擇 .ics 檔或個人訂閱網址，App 不保留網址。

## Build and verify

The app ID is `app.ntucool.companion`. Version 2.0.2 (code 18) targets Android 16 (API 36) with a minimum of API 26. The launcher is StudentActivity. It uses standard Android views and the Android document picker, with no ABI-specific libraries, storage permissions or companion server. The non-exported CampusActivity hosts NTU pages in a separate process. The non-exported AcademicActivity, CourseActivity, WebmailService and private CoolProvider share this process. CourseActivity checks the current account and uses the Canvas submission API only after explicit review and confirmation. Course downloads use the system document picker. No session data passes to the destination provider. WebmailService is bound only while Mail is visible. It uses a detached renderer with network images disabled and no saved login adapter. The inbox checks a per-request account binding and receives validated display data or one requested attachment through a private pipe. AcademicActivity uses direct HTTPS with the NTU session, parses records locally with jsoup and uses a detached WebView when dynamic content requires it. Only a verified NTU authentication page can attach to its window. CoolProvider handles the COOL data connection. It uses the existing app session for same-origin, read-only HTTPS GET requests to fixed COOL endpoints. It blocks redirects and passes selected fields over an internal pipe. The optional sign-in helper uses an origin-restricted one-use WebMessagePort for a dedicated COOL, myNTU or explicitly opted-in Student Webmail login. The packaged sign-in scripts and academic reader contain no user data. The reader is restricted to the grade and ePortfolio routes at if190.aca.ntu.edu.tw and portal.aca.ntu.edu.tw. No Java object is exposed to JavaScript. The planner stores no passwords or sign-in tokens. On Android 9 and newer it uses a dedicated WebView data directory. The non-exported PlannerActivity is retained for upgrades from 1.0 so students can retrieve a backup from the original WebView storage.

Calendar imports support up to 2 MB and 2,000 items. Weekly, daily and common monthly and annual repeats are expanded across the past year and next two years. Unsupported entries are reported at preview. The JSON backup limit is 16 MB. Time-zone identifiers use the device IANA database. The native UI shares the web edition’s sample courses, icons and covers. Only the legacy 1.0 recovery screen retains the old campus artwork. The included DM Sans TTF is the Latin variable-weight file from @fontsource-variable/dm-sans, decompressed with fontTools. Its license accompanies the font.

Use Node.js 24 with npm, JDK 21, Python 3.10+, Bash 4+, curl, zip, unzip, sha256sum and an Android SDK with the Android 36 platform and build tools 36.0.0. Set `ANDROID_HOME` to the SDK directory. From the project root, run

```sh
npm ci
npm run apk
(cd release && sha256sum -c NTU-One.apk.sha256)
```

The initial build downloads Android JavaMail and Activation 1.6.7, jsoup 1.18.3 and PdfBox-Android 2.0.27.0 from Maven Central and checks pinned SHA-256 digests. Their licenses and notices are included in Settings. You can prepopulate `NTU_MAIL_LIBS` with both mail JARs. For offline builds also provide `android/build/records/jsoup-1.18.3.jar` and `android/build/pdf/pdfbox-android-2.0.27.0.aar`. The build checks signing, alignment, package identity, launch activity, API levels, permissions, archive integrity and offline resources. The resulting files are `release/NTU-One.apk` and `release/NTU-One.apk.sha256`.

On the first build, the script creates a private signing identity under `android/signing/` or an explicit `NTU_SIGNING_DIR`. Both the key and its password file are required for future releases. Keep them private, back them up securely, and leave them out of source archives. A fresh source checkout generates a different signer. Android accepts in-place updates only when the application ID and signing identity match. Increase the version code in `AndroidManifest.xml` for new releases.

Run the bottom bar, course content, Webmail folder, myNTU, grade weights, grade statistics, automatic sign-in, native Canvas API, refresh, calendar, date, privacy, backup and interoperability checks with `python3 android/test/check.py` using installed Android SDK sources or the SDK sources ZIP as the first argument. Run `python3 android/test/check_mail.py` with OpenSSL and keytool installed for MIME, read-only POP3S and SMTP tests against temporary loopback TLS servers. All accounts and messages in the test are synthetic. Run `node android/test/check_cool_grades.mjs` for rendered student grade tables. Run `node android/test/check_academic.mjs` for synthetic academic-page tests. Run `node android/test/check_webmail_sync.mjs` for account-bound folder reads. After building the app, run `python3 android/test/build_sync_test.py /tmp/sync-test.apk` and follow the installation and instrumentation commands at the top of that script. This disposable, offline test app exercises the native read setting, folder sync, expired sessions, attachment transfer, cache, cancellation and timeout. On WebView versions below 96 it checks the native update prompt. Run `node android/test/check_webmail_form.mjs` and `node android/test/check_webmail_folder.mjs` for the Student Webmail adapter and folder navigation. Run `node android/test/check_cool_form.mjs` and `node android/test/check_myntu_form.mjs` for offline Chromium checks of the login form, origin, form changes and duplicate messages. The optional Playwright Chromium test reads the packaged legacy screen directly and checks both languages, offline startup, calendar files, task notes, reload and export messaging. To install on a connected test device, use Android SDK Platform-Tools.

```sh
node android/check-assets.mjs
adb install -r release/NTU-One.apk
adb shell am start -W -n app.ntucool.companion/.StudentActivity
```

The host tests include synthetic submission history, account and assignment checks, multipart uploads, rejected requests, lost responses and download limits. To test the homework screens on a disposable emulator, run the commands below. The test APK has no Internet permission. It supplies synthetic COOL responses and intercepts Android’s document picker for sample files. A passing run reports `first=PASS`, `attempts=PASS`, `history=PASS`, `link=PASS`, `picker=PASS`, `preview=PASS`, `downloads=PASS`, `document=PASS` and `form=PASS`.

```sh
python3 android/test/build_sync_test.py /tmp/homework-test.apk
adb install --no-incremental /tmp/homework-test.apk
adb shell am instrument -w app.ntucool.synccheck/app.ntucool.companion.HomeworkUiTest
adb uninstall app.ntucool.synccheck
```

On a disposable emulator, run the Android Keystore, PDF viewer and mail attachment tests below. The test package uses fictional credentials, generated PDFs, a temporary signing identity and no network permissions. A successful run reports `vault=PASS`, `savedMail=PASS`, `coolVault=PASS`, `pdf=PASS` and `attachments=PASS`.

```sh
python3 android/test/build_vault_test.py /tmp/vault-check.apk
adb install --no-incremental /tmp/vault-check.apk
adb shell am instrument -w app.ntucool.vaultcheck/app.ntucool.companion.MailVaultTest
adb shell am instrument -w app.ntucool.vaultcheck/app.ntucool.companion.PdfPreviewTest
adb shell am instrument -w app.ntucool.vaultcheck/app.ntucool.companion.MailPreviewTest
adb uninstall app.ntucool.vaultcheck
```

On the device, check that the dashboard loads offline, Back dismisses a dialog first, and the Android document picker opens for imports and exports. Reopen the app and confirm the planner retains changes.
