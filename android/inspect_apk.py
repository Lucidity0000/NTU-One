"""Release checks for the complete, signed Android package."""
import re
import subprocess
import sys
from pathlib import Path
from zipfile import ZipFile

apk, aapt = sys.argv[1:3]
def info(command):
    return subprocess.check_output([aapt, "dump", command, apk], text=True)

badging = info("badging")
for value in ("package: name='app.ntucool.preview'", "sdkVersion:'26'",
              "targetSdkVersion:'36'", "launchable-activity: name='app.ntucool.preview.StudentActivity'"):
    assert value in badging, (value, badging[:1200])
assert "application-debuggable" not in badging
for locale in ("", "-zh"):
    assert f"application-label{locale}:'NTU One'" in badging
assert "versionCode='31'" in badging and "versionName='3.0'" in badging
assert re.findall(r"uses-permission: name='([^']+)'", info("permissions")) == ["android.permission.INTERNET", "android.permission.READ_CALENDAR", "android.permission.WRITE_CALENDAR"]
manifest = subprocess.check_output([aapt, "dump", "xmltree", apk, "AndroidManifest.xml"], text=True)
assert re.search(r"android:usesCleartextTraffic\(.*?\)=\(type 0x12\)0x0\b", manifest)
assert re.search(r"android:allowBackup\(.*?\)=\(type 0x12\)0x0\b", manifest)
activities = manifest.split("E: activity (")[1:]
assert len(activities) == 6
for name in ["CampusActivity", "PlannerActivity", "AcademicActivity", "CourseActivity", "WidgetSettingsActivity"]:
    entry = next(item for item in activities if name in item)
    assert re.search(r"android:exported\(.*?\)=\(type 0x12\)0x0\b", entry), entry
assert ":campus" in manifest
services = [item.split("E: ", 1)[0] for item in manifest.split("E: service (")[1:]]
assert len(services) == 4
for name, permission in [(".WidgetListService", "BIND_REMOTEVIEWS"), (".WidgetRefresh", "BIND_JOB_SERVICE")]:
    entry = next(item for item in services if name in item)
    assert "android.permission." + permission in entry
    assert re.search(r"android:exported\(.*?\)=\(type 0x12\)0x0\b", entry)
service = next(item for item in services if ".PdfSearchService" in item)
assert ".PdfSearchService" in service and ":pdfsearch" in service
assert re.search(r"android:isolatedProcess\(.*?\)=\(type 0x12\)0xffffffff", service)
assert re.search(r"android:exported\(.*?\)=\(type 0x12\)0x0\b", service)
mail_service = next(item for item in services if ".WebmailService" in item)
assert ".WebmailService" in mail_service and ":campus" in mail_service
assert re.search(r"android:exported\(.*?\)=\(type 0x12\)0x0\b", mail_service)
widgets = [part.split("E: provider (")[0] for part in manifest.split("E: receiver (")[1:]]
assert len(widgets) == 2
for provider in (".NextWidget", ".CalendarWidget"):
    widget = next(part for part in widgets if provider in part)
    assert "android.appwidget.provider" in widget
    assert re.search(r"android:exported\(.*?\)=\(type 0x12\)0x0\b", widget)
widget_info = subprocess.check_output([aapt, "dump", "xmltree", apk, "res/xml/next_up.xml"], text=True)
assert "app.ntucool.preview.WidgetSettingsActivity" in widget_info
widget_task, = manifest.split("E: activity-alias (")[1:]
assert ".NextWidgetTask" in widget_task and ".StudentActivity" in widget_task
assert re.search(r"android:exported\(.*?\)=\(type 0x12\)0x0\b", widget_task)
shortcuts = subprocess.check_output([aapt, "dump", "xmltree", apk, "res/xml/shortcuts.xml"], text=True)
assert shortcuts.count("E: shortcut (") == 4
assert shortcuts.count('="app.ntucool.preview.StudentActivity"') == 4
for action in ("MAIL", "CALENDAR", "TASKS", "MYNTU"):
    declared = '="app.ntucool.preview.OPEN_' + action + '"'
    assert declared in shortcuts and declared in manifest
provider = manifest.split("E: provider (")[1].split("E: activity (")[0]
assert "CoolProvider" in provider and "app.ntucool.preview.cool" in provider and ":campus" in provider
for key in ("grantUriPermissions", "exported"):
    assert re.search(r"android:" + key + r"\(.*?\)=\(type 0x12\)0x0\b", provider)
assert "android:networkSecurityConfig" not in manifest, "Release must use Android's system trust store"
with ZipFile(apk) as archive:
    files = set(archive.namelist())
    assert len(files) == len(archive.namelist())
    assert archive.testzip() is None
    assert {"res/layout/next_up.xml", "res/xml/next_up.xml", "res/xml/shortcuts.xml"} <= files
    assert {"res/xml/calendar_widget.xml", "res/layout/calendar_widget.xml", "res/layout/calendar_week.xml",
            "res/layout/calendar_day.xml"} <= files
    assert "assets/mobile/demo.json" in files and "assets/mobile/DM-Sans.ttf" in files
    assert len([name for name in files if name.startswith("assets/mobile/") and name.endswith(".png")]) >= 40
    assert {"META-INF/mailcap", "META-INF/javamail.default.providers", "META-INF/mailcap.default"} <= files
    assert archive.read("assets/cool-login.js") == (Path(__file__).parent / "cool-login.js").read_bytes()
    assert archive.read("assets/myntu-login.js") == (Path(__file__).parent / "myntu-login.js").read_bytes()
    for helper in ("cool-grades.js", "grade-example.mp4", "academic.js", "webmail-folder.js", "webmail-login.js", "webmail-sync.js"):
        assert archive.read("assets/" + helper) == (Path(__file__).parent / helper).read_bytes()
    for language in ("en","zh"):
        calendar = "academic-" + language + ".tsv"
        assert archive.read("assets/mobile/" + calendar) == (Path(__file__).parent / calendar).read_bytes()
    dex = archive.read("classes.dex")
    for token in (b"portalSlot",b"sharedMailProvider",b"https://web2.cc.ntu.edu.tw",b"myntu-login.js",b"academic.js",b"https://course.ntu.edu.tw/",b"portalServices", b"AcademicActivity", b"webmail-folder.js", b"webmail-login.js", b"org/jsoup/Jsoup"):
        assert token in dex, token
    assert b"app.ntucool.companion" not in dex
    for component in (b"CalendarWidget", b"CourseDates", b"CourseTimetable", b"ScheduleImport",
                      b"CatalogSchedule", b"CampusMap", b"MapLayers", b"CampusBuildings", b"AcademicCalendar", b"GoogleCalendar", b"GoogleStore", b"GoogleDates", b"TermDates",
                      b"HomeSettings", b"HomeLayout", b"ShortcutPicker", b"DragRows", b"Appearance", b"AcademicActivity", b"AcademicHtml", b"AcademicHttp", b"NativeOffice",
                      b"MailAttachments", b"MailLinks", b"MailFile", b"MailFolders", b"MailStorage", b"WebmailFolder",
                      b"PdfSearchService", b"PdfSearch", b"PdfLinks", b"LegacyPdfText",
                      b"WebmailService", b"WebmailConnection", b"WebmailDownload", b"WebmailPipe",
                      b"WebmailSync", b"WebmailSnapshot", b"WebmailInbox", b"WebmailMessage", b"GradePlan",
                      b"CourseDownload", b"Homework", b"HomeworkView", b"HomeworkHttp", b"WorkPicker", b"WorkFile",
                      b"GradeControls", b"CourseActivity", b"CourseTransfer", b"CourseMedia", b"PdfPreview",
                      b"AcademicLogin", b"GradeRefresh", b"CoolRenderedGrades", b"CourseApi", b"CoolGradePage", b"NavLayout", b"Navigation"):
        assert b"Lapp/ntucool/preview/" + component + b";" in dex, component
    assert b"jsoup 1.18.3 (MIT)" in archive.read("assets/planner/notices.txt")
    assert b"PdfBox-Android 2.0.27.0" in archive.read("assets/planner/notices.txt")
    assert "assets/com/tom_roush/fontbox/resources/cmap/Adobe-CNS1-UCS2" in files
    if "android.permission.INTERNET" in info("permissions"):
        for fragment in (b"SyntheticData", b"native13qa", b"FixtureRunner", b"MailVaultTest", b"PdfPreviewTest", b"MailPreviewTest", b"WebmailSyncTest",
                         b"HomeworkTest", b"HomeworkUiTest", b"PreferencesUiTest", b"StableUiTest", b"CalendarProviderTest", b"GoogleDatesTest",
                         b"localdevice150", b"localdevice190", b"FixtureReader", b"AcademicHtmlTest", b"NativeOfficeTest", b"Offline NTU QA", b"Mina Lin"):
            assert fragment not in dex, fragment
    for fragment in (b"Total points earned", b"Good morning", b"Good afternoon", b"Good evening"):
        assert fragment not in dex, fragment
    for fragment in (b"score_statistics", b"myNTU", b"https://my.ntu.edu.tw/"):
        assert fragment in dex, fragment
    assert dex.startswith(b"dex\n")
    # Opening a reviewed HTTPS destination in the system chooser is the only allowed
    # outbound VIEW. Keep campus login, account sessions and file contents in the app.
    method = b""
    outbound = []
    with subprocess.Popen([Path(aapt).with_name("dexdump"), "-d", apk], stdout=subprocess.PIPE) as dump:
        for line in dump.stdout:
            if b"|[" in line:
                method = line.split(b"] ", 1)[-1].split(b":", 1)[0]
            if b'"android.intent.action.VIEW"' in line:
                outbound.append(method)
        assert dump.wait() == 0
    assert outbound == [b"app.ntucool.preview.MailLinks.open"], outbound
    for text in (b"android.intent.action.SENDTO",
                 b"addJavascriptInterface", b"setWebContentsDebuggingEnabled",
                 b"setHostnameVerifier", b"localportal", b"cloudproxy"):
        assert text not in dex, text
    for text in (b"content://app.ntucool.preview.cool/active",
                 b"https://cool.ntu.edu.tw/api/v1/", b"users/self/profile", b"android.intent.action.OPEN_DOCUMENT", b"android.intent.action.CREATE_DOCUMENT",
                 b"https://cool.ntu.edu.tw/", b"https://webmail2.ntu.edu.tw/",
                 b"msa.ntu.edu.tw", b"ccms.ntu.edu.tw", b"smtps.ntu.edu.tw",
                 b"postWebMessage", b"createWebMessageChannel", b"https://adfs.ntu.edu.tw",
                 b"AndroidKeyStore", b"AES/GCM/NoPadding", b"native-mail.bin", b"native-cool.bin",
                 b"Lcom/sun/mail/pop3/POP3SSLStore;", b"Lcom/sun/mail/smtp/SMTPSSLTransport;"):
        assert text in dex, text
    assert not any(name.startswith("lib/") for name in files), "Unexpected ABI restriction."
    for name in files:
        assert name in {"META-INF/javamail.charset.map", "META-INF/javamail.default.address.map"} or not name.lower().endswith((".env", ".jks", ".keystore", ".p12", ".pem", ".map"))
    assets = {n.removeprefix("assets/planner/") for n in files if n.startswith("assets/planner/")}
    assert {"index.html", "icon.svg", "campus.png", "alex.svg", "notices.txt"}.issubset(assets)
    assert len([n for n in assets if n.startswith("covers/")]) == 6
    assert any(n.startswith("assets/import.worker-") and n.endswith(".js") for n in assets)
    assert any(n.startswith("assets/dm-sans-") and n.endswith(".woff2") for n in assets)
    html = archive.read("assets/planner/index.html").decode()
    for path in re.findall(r'(?:href|src)="/([^"]+)"', html):
        assert path in assets, path
    bundle = next(n for n in assets if n.startswith('assets/index-') and n.endswith('.js'))
    script = archive.read("assets/planner/" + bundle)
    assert b"NTU_COOL_EXPORT_V1" in script
    assert b"/api/status" not in script, "Unexpected startup request in Android edition"
    print(f"Verified {Path(apk).name} with {len(assets)} offline assets. Min API 26, target 36, internet plus opt-in calendar access.")
