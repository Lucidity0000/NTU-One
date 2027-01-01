# NTU One

An independent Android app for National Taiwan University students. See your courses, grades, mail, and myNTU services in English or Traditional Chinese. NTU One is a student project and has no official affiliation with the university.

**[Download NTU One 3.0 for Android](https://raw.githubusercontent.com/Lucidity0000/NTU-One/73f402206bb342bacb03dc02f9d2456476305094/v3.0/NTU-One-3.0.apk)** · [SHA-256 checksum](https://raw.githubusercontent.com/Lucidity0000/NTU-One/73f402206bb342bacb03dc02f9d2456476305094/v3.0/NTU-One-3.0.apk.sha256) · [Release notes](https://github.com/Lucidity0000/NTU-One/releases/tag/v3.0)

**Updating from Preview 13**  Open the signed APK and choose **Update**. This keeps your planner, settings and sign-in storage.

**Moving from GitHub 2.0.2 or earlier**  Keep the old app installed. In 2.0.2, choose **Profile → Settings → Planner backup → Download backup**. Android installs 3.0 alongside it because the signing identity changed. In 3.0, choose **Profile → Planner backup → Restore backup** before adding new data. Sign in again for live services. Verify your data before removing the old copy. Login details, device settings and mail stay with the old installation.

## Android

1. Install the APK on Android 8.0 or later. Follow the upgrade steps above if you already use NTU One.
2. Select **Try demo** to explore with fictional data, or sign in to connect your NTU account. Saving your login is optional.
3. Open a course to read materials, check deadlines, or plan grades. Tap the avatar for **Profile**. Choose **Bottom bar & start page** to customize the tabs and starting page.

Tap a connected assignment to expand its submission and attempts in place. Use the pencil beside the task for notes and grades. Review files, text or a link before submitting, then check the receipt and earlier attempts. Tap the download icon beside a course file or a submitted file to save a copy. See [Homework](android/README.md#homework) for supported assignments and a practice exercise.

The default Android tabs are **Home, Courses, Tasks, Grades** and **Mail**. Choose **Profile → Customize Home** to drag sections into place, hide them, or add up to three shortcuts to app actions and myNTU services. The shortcuts start empty. The new mail section stays visible when there are no messages and includes a refresh button. Set the visible limits for **New mail** and **To-do list** separately. Short lists shrink to fit. Swipe between your chosen tabs or between sections in an open course. Dark mode is the default for the app and both widgets.

Open **Courses → a course → Dates** to see class times, deadlines and calendar events. Look up a missing section with **Find in NTU Course**. **Import class dates** lets you check the teaching range and exact meetings before adding anything. Choose **myNTU → Campus map** for building search, or tap a classroom in the timetable.

Open **Tasks** for the two-week calendar and task list. Tap the month to expand, a date for its tasks and events, or **All dates** to include undated tasks. **Profile → Calendar view** changes the default. **Profile → Home screen widget** offers a to-do list and a calendar with one-week, two-week and month views. The native **Academic calendar** checks NTU’s public revision date. **Profile → Google Calendar** optionally displays a selected Google calendar and publishes the NTU dates you choose through Android’s calendar service.

In **Courses**, hold and drag a card to rearrange the grid. In **Tasks**, use the calendar beside an assignment to add or change a personal deadline. COOL’s official deadline still applies. Tap the sort control to switch directions. **Past** includes all elapsed deadlines and starts with the most recent.

When a saved login is available, myNTU and **Mail → Sign in and retry** show native progress during sign-in. If NTU needs input, choose **Continue to NTU sign-in** to see the official form.

Read the [Android guide](android/README.md) for mail setup, account privacy, grade calculations, backups, and [build instructions](android/README.md#build-and-verify). The Android source, assets and tests are in [android/](android/).

**繁體中文**　NTU One 是非官方臺大校園應用程式，整合 NTU COOL、臺大信箱與 myNTU。請使用 Android 8.0 以上版本。使用 Preview 13 的同學可直接更新至 3.0。使用 GitHub 2.0.2 或更早版本的同學請保留舊版，先下載計畫備份，再安裝新版、還原備份並重新登入，確認資料完整後再移除舊版。開啟「課程 → 行程」可查看課表與截止日期，確認後才會匯入上課日期。另可從 myNTU 開啟校園地圖，或在主畫面加入行事曆小工具。詳見 [Android 使用說明](android/README.md)。

## Web planner · NTU COOL Companion

The separate web edition supports planning on phones and computers. Both editions use Taipei time (UTC+8). For a local planner, use **Save link as** on [the standalone HTML file](https://raw.githubusercontent.com/Lucidity0000/NTU-One/f9ff31aeaa2c67a1ec5806267210de46063c127e/v2.0.2/NTU-COOL.html). For a hosted installation, download [the prebuilt web server](https://raw.githubusercontent.com/Lucidity0000/NTU-One/f9ff31aeaa2c67a1ec5806267210de46063c127e/v2.0.2/NTU-COOL.zip).

1. Open the web app. **Demo student** shows fictional courses, grades and announcements. Try the calendar, star a course, or search with **Ctrl+K** or **⌘K**.
2. Open the avatar menu and choose **Exit demo**. Add your courses, class times, tasks, notes and points. Set your display name in the avatar menu.
3. To bring in existing deadlines, choose **Import calendar** from the avatar menu. You can also start this directly from the demo. Review the preview before you import.
4. Use the avatar menu to switch between **English** and **繁體中文**.

Use [NTU COOL](https://cool.ntu.edu.tw/) for submissions, course materials and official grades. Checking off a task only updates this planner. Grade percentages use the points shown in the app. Instructors can weight grades differently.

### 網頁版快速開始

1. 首次開啟會顯示虛構的示範學生。點右上角頭像，選擇「繁體中文」切換語言，再選「使用個人計畫」。
2. 新增課程、每週上課時間、作業與成績。日期和時間一律採用臺北時間。
3. 若校方提供行事曆下載，請在 [NTU COOL 行事曆](https://cool.ntu.edu.tw/calendar) 儲存 `.ics` 檔，回到頭像選單點「匯入行事曆」。先預覽再匯入，日期變動時請重新匯入。請勿分享私人行事曆連結。
4. 個人資料保存在目前的瀏覽器。換裝置或清除網站資料前，請到頭像選單的「計畫備份」下載備份。備份包含私人筆記與成績，請妥善保管。
5. iPhone 或 iPad 可在 Safari 的「分享」選單點「加入主畫面」。Android 可在 Chrome 選單點「安裝應用程式」或「加入主畫面」。

這是非官方學習助手。勾選作業只會更新個人進度，仍須至 [NTU COOL](https://cool.ntu.edu.tw/) 繳交作業並查詢正式成績。即時連線需要校方核准的開發者金鑰。

In builds from this branch, the web planner also supports dragging course cards, changing the sort direction in Tasks and setting a personal deadline. On the web, open a task and use the edit button. The avatar menu brings together account, language, sync and backup controls. Older Settings links open the same menu. The hosted connection stays read-only.

目前原始碼中的網頁版可長按拖曳課程、調整作業排序，並在待辦編輯畫面設定或還原自訂期限。自訂期限只會變更個人計畫，仍須依 COOL 的正式期限繳交。帳號、語言、同步與備份功能已整合到頭像選單。

## Calendar and storage

- If **Calendar Feed** is available in your [NTU COOL calendar](https://cool.ntu.edu.tw/calendar), save the iCalendar file locally. Keep its private feed URL to yourself. The app reads the saved file on your device.
- Files can contain up to 2 MB and 2,000 imported items. Recurring events expand from 365 days ago through 730 days ahead. The preview flags skipped items and partial imports. The planner recognizes Canvas assignment links and common task labels. Check the result against your course.
- Import a fresh copy to refresh deadlines. To-do entries without a start or due date appear in Tasks with no date. Matching calendar IDs update existing items and preserve task completion, personal deadlines and notes. Items absent from the new file remain in the planner until you remove them.
- **Tasks → Export calendar** saves dated tasks and calendar events, including descriptions and locations. It omits private task notes, course notes, grades and undated tasks.
- **Avatar → Planner backup** in the personal planner saves a plain JSON file with all your personal courses, tasks, events, grades and notes. Use **Restore backup** on the new device, review the counts, then confirm. Restoring replaces the current personal planner. Keep backups private.
- Demo and personal data are stored separately in your browser for each site or file. Clearing site data, losing the device or closing a private browsing session can erase that copy. A private preview and a new hosted address have separate storage.

## Choose how to run it

**Install on a phone or desktop.** Open the hosted app over HTTPS in its own browser tab. In Safari on iPhone or iPad, choose **Share → Add to Home Screen**. In Chrome or Edge, use **Install app** or **Add to Home screen** where supported. After the first successful online visit, the installed web app caches its static files for offline planning. Accessing university pages and refreshing a connected account require internet access.

**Use the standalone file.** Open the downloaded `NTU-COOL.html` in a modern desktop browser. It contains its own artwork, fonts, code and calendar importer. It supports local planning and backups. Installation and university sign-in require the hosted version. Some browsers or managed devices restrict local HTML or its storage. If that happens, use the prebuilt server below.

**Run the bundled server.** Extract the ZIP first. With Node.js 24 installed, open a terminal in the extracted `NTU-COOL` folder and run `npm start`. This version includes `dist/` and needs no package installation to start. Open [the local app](http://localhost:3000/). The server listens on all interfaces by default. Set `HOST=127.0.0.1` for local-only access and `PORT` to change the port.

**Build from source.** Use Node.js 24 and npm. The source uses React, TypeScript and Vite. Run the following in the project folder.

```sh
npm ci
npm run build
npm start
```

Use `npm run dev` for frontend development. Run `npm run portable` to rebuild both the hosted app and the single HTML file. The production server uses Node built-ins and serves the app at the origin root. Third-party notices are included in `dist/notices.txt` and in the standalone file.

## Optional read-only NTU COOL connection for the hosted web app

The default build works without credentials. Live synchronization requires an NTU-approved Canvas OAuth developer key and compatible endpoints at `cool.ntu.edu.tw`. The connection has been tested with simulated responses. It has not been verified against a live student account.

1. Register the exact callback URL, for example `https://planner.example.edu/api/callback`. Use a stable HTTPS origin and a reverse proxy that forwards the app and `/api/` to the same server.
2. At the server, copy `.env.example` to `.env`. Set `APP_ORIGIN` to the registered origin without a path, plus `COOL_CLIENT_ID` and `COOL_CLIENT_SECRET`. Keep the secret server-side. The default scopes in `server/canvas.mjs` request read access to the profile, courses, assignments, announcements and calendar events. Set `COOL_SCOPES` only to match approved permissions.
3. Run `node --env-file=.env server/start.mjs` with a built `dist/`. Alternatively, inject the environment variables at runtime and run `npm start`. Choose **Avatar → Connect NTU COOL** and sign in on the university website.
4. Use **Sync now** to refresh. The adapter reads up to 40 available active student courses, with at most 10 pages of 100 items per list. It requests announcements from the last 120 days and calendar events from 30 days ago through 120 days ahead. A partial refresh can retain previously fetched entries.

The single-process server keeps tokens in memory for up to one hour, uses an HttpOnly session cookie and disables caching for API responses. Restarting the server ends app sessions. Connected data and planner annotations use tab session storage. Sign out from the app when finished. This clears the tab's connected planner and asks NTU COOL to revoke the token. The university website has its own separate sign-out.

## Verification

```sh
npm test
npx playwright install chromium
npm run check
```

The full web check builds the hosted and standalone versions and runs browser tests with Playwright, including keyboard navigation, responsive layouts, automated accessibility checks, offline restart, backup transfer, calendar files and simulated account sync. Tests use a local production server on port 4173. The browser runner uses `CHROMIUM_PATH`, system Chromium when available, or Playwright Chromium. To test another browser, install it with Playwright and set `TEST_BROWSER=firefox`.

The standalone test feeds the exact HTML file to the browser and blocks all other HTTP requests. Managed Chromium restricts direct file navigation, so local-file policy and storage behavior still depend on the device. Phone layouts were tested using browser viewports.
