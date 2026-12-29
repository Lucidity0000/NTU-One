# NTU COOL Companion for Android

## Install

1. Download **NTU-COOL.apk** on Android 8.0 or later.
2. Open the APK in Downloads and tap **Install**. If Android asks for permission to install from this source, you can allow it for that browser or file manager and turn it off afterward. Keep Google Play Protect enabled.
3. Open **NTU COOL Companion**. It starts with sample classes. Tap the avatar and choose **Use personal planner** or **Import calendar**. The avatar menu also switches between English and 繁體中文.

Version 1.1.0 is an independently signed Android app. The native planner, calendar, course lists, grades, search and backups work without Android System WebView. It requests no Android permissions and works without a server or internet connection. University links and sign-in open outside the planner. Submit assignments and check official grades at [NTU COOL](https://cool.ntu.edu.tw/). This edition does not automatically sync a university account.

## Keep your data

Use **Settings → Planner backup → Download backup** in the personal planner before uninstalling, clearing app data or changing devices. The JSON backup includes your private notes and grades. Move it privately to your new device. Select **Use personal planner → Settings → Restore backup** and review the item counts before confirming. Restoring replaces existing personal planner data.

If you installed the earlier 1.0 APK, update it in place to keep access to the original data. Choose **More → Settings → Open the 1.0 planner** if available, export a personal backup in the old planner, then return to **Settings → Restore backup**. Only the optional 1.0 screen needs an updated System WebView.

The Android app and the web app have separate storage. You can use the same backup to move between them. The calendar export is a separate `.ics` file and omits private notes and grades. Updated `.ics` files from NTU COOL can refresh deadlines when you import them again.

## 安裝與匯入

在 Android 8.0 以上的手機下載並開啟 **NTU-COOL.apk**，點選「安裝」。如果系統要求授權，可以只允許目前使用的瀏覽器或檔案管理員安裝應用程式，完成後再關閉此權限。1.1.0 新版以 Android 原生介面執行，不需要 WebView。

點選右上角頭像即可切換「繁體中文」、選擇「使用個人計畫」或「匯入行事曆」。此為非官方離線版，不會自動同步校方帳號。請在 [NTU COOL](https://cool.ntu.edu.tw/) 繳交作業及確認正式成績。

若從 1.0 版升級，請直接安裝更新。可至「更多 → 設定 → 開啟 1.0 版計畫」下載先前的個人備份，回到新版本後再還原。只有舊版介面需要 WebView。

網頁版與 Android 版資料分開儲存。若要移轉資料，請在個人計畫中開啟「設定 → 計畫備份 → 下載備份」。在另一個裝置或版本選擇「還原備份」。備份檔包含筆記與成績，請妥善保管。還原會取代原有的個人計畫。解除安裝前請先備份。

## Build and verify

The app ID is `app.ntucool.companion`. Version 1.1.0 (code 2) targets Android 16 (API 36) with a minimum of API 26. The launcher is StudentActivity. It uses standard Android views and the Android document picker, with no ABI-specific libraries, network access, storage permissions or dependency on a running server. The non-exported PlannerActivity is retained for upgrades from 1.0 so students can retrieve a backup from the original WebView storage.

Calendar imports support up to 2 MB and 2,000 items. Weekly, daily and common monthly and annual repeats are expanded across the past year and next two years. Unsupported entries are reported at preview. The JSON backup limit is 16 MB. Time-zone identifiers use the device IANA database. The native UI uses the same sample courses, campus image, icons and covers as the web edition. The included DM Sans TTF is the Latin variable-weight file from @fontsource-variable/dm-sans, decompressed with fontTools. Its license accompanies the font.

Use Node.js 24 with npm, JDK 21, Python 3.10+, Bash 4+, zip, unzip, sha256sum and an Android SDK with the Android 36 platform and build tools 36.0.0. Set `ANDROID_HOME` to the SDK directory. From the project root, run

```sh
npm ci
npm run apk
(cd release && sha256sum -c NTU-COOL.apk.sha256)
```

The build checks signing, alignment, package identity, launch activity, API levels, permissions, archive integrity and offline resources. The resulting files are `release/NTU-COOL.apk` and `release/NTU-COOL.apk.sha256`.

On the first build, the script creates a private signing identity under `android/signing/` or an explicit `NTU_SIGNING_DIR`. Both the key and its password file are required for future releases. Keep them private, back them up securely, and leave them out of source archives. A fresh source checkout generates a different signer. Android accepts in-place updates only when the application ID and signing identity match. Increase the version code in `AndroidManifest.xml` for new releases.

Run the native calendar, date, privacy, backup and interoperability checks with `python3 android/test/check.py` using installed Android SDK sources or the SDK sources ZIP as the first argument. The optional Playwright Chromium test reads the packaged legacy screen directly and checks both languages, offline startup, calendar files, task notes, reload and export messaging. To install on a connected test device, use Android SDK Platform-Tools.

```sh
node android/check-assets.mjs
adb install -r release/NTU-COOL.apk
adb shell am start -W -n app.ntucool.companion/.StudentActivity
```

On the device, check that the dashboard loads offline, Back dismisses a dialog first, and the Android document picker opens for imports and exports. Reopen the app and confirm the planner retains changes.
