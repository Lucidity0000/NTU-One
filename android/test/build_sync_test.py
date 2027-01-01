"""Build a disposable, permissionless test app after npm run apk.

python3 android/test/build_sync_test.py /tmp/sync-test.apk
adb install /tmp/sync-test.apk
adb shell am instrument -w app.ntucool.synccheck/app.ntucool.companion.WebmailSyncTest
# Run only the native Home inbox tests without a WebView.
adb shell am instrument -w -e scope home app.ntucool.synccheck/app.ntucool.companion.WebmailSyncTest
adb shell am instrument -w app.ntucool.synccheck/app.ntucool.companion.HomeworkUiTest
adb shell am instrument -w app.ntucool.synccheck/app.ntucool.companion.PlannerUiTest
adb shell am instrument -w app.ntucool.synccheck/app.ntucool.companion.SignInUiTest
adb shell am instrument -w app.ntucool.synccheck/app.ntucool.companion.PreferencesUiTest
adb shell am instrument -w app.ntucool.synccheck/app.ntucool.companion.StableUiTest
adb uninstall app.ntucool.synccheck
"""
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
import zipfile

ROOT = Path(__file__).resolve().parents[2]
BUILD = ROOT / "android/build"
JAVA = ROOT / "android/src/app/ntucool/companion"
SDK = Path(os.environ["ANDROID_HOME"])
PLATFORM = SDK / "platforms/android-36/android.jar"
TOOLS = SDK / "build-tools/36.0.0"
MAIL = Path(os.getenv("NTU_MAIL_LIBS", BUILD / "mail"))
DEPS = [MAIL / "android-mail.jar", MAIL / "android-activation.jar",
        BUILD / "records/jsoup-1.18.3.jar", BUILD / "pdf/pdfbox.jar"]
latest = max((p for p in BUILD.glob("compile-*") if (p / "mail-data").exists()),
             key=lambda p: p.stat().st_mtime, default=None)
if latest is None:
    raise SystemExit("Run npm run apk first to generate resources and assets.")
out = Path(sys.argv[1]).resolve()
if out.suffix != ".apk" or out.exists():
    raise SystemExit("Choose an unused .apk path.")


def run(*args, env=None):
    subprocess.run(args, check=True, env=env)


with TemporaryDirectory(dir=out.parent) as tmp:
    work = Path(tmp)
    manifest = work / "AndroidManifest.xml"
    manifest.write_text("""<manifest xmlns:android="http://schemas.android.com/apk/res/android"
        package="app.ntucool.synccheck" android:versionCode="1" android:versionName="test">
        <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36" />
        <application android:allowBackup="false" android:name="app.ntucool.companion.CompanionApp"
            android:theme="@style/Theme.Planner" android:label="Offline sync fixture">
            <activity android:name="app.ntucool.companion.StudentActivity" android:exported="false"
                android:screenOrientation="portrait" android:launchMode="singleTop" />
            <activity-alias android:name="app.ntucool.companion.NextWidgetTask"
                android:targetActivity="app.ntucool.companion.StudentActivity" android:exported="false" />
            <activity android:name="app.ntucool.companion.CourseActivity" android:exported="false"
                android:screenOrientation="portrait" />
            <activity android:name="app.ntucool.companion.CampusActivity" android:exported="false" />
            <activity android:name="app.ntucool.companion.AcademicActivity" android:exported="false" />
            <activity android:name="app.ntucool.companion.SignInUiTest$Results" android:exported="false" />
            <provider android:name="app.ntucool.companion.CoolProvider" android:exported="false"
                android:authorities="app.ntucool.synccheck.cool" />
            <provider android:name="app.ntucool.companion.HomeworkUiTest$Documents"
                android:authorities="app.ntucool.testdocs" android:exported="false" />
            <service android:name="app.ntucool.companion.WebmailService" android:exported="false"
                android:process=":campus" />
        </application>
        <instrumentation android:name="app.ntucool.companion.HomeworkUiTest"
            android:targetPackage="app.ntucool.synccheck" />
        <instrumentation android:name="app.ntucool.companion.SignInUiTest"
            android:targetPackage="app.ntucool.synccheck" />
        <instrumentation android:name="app.ntucool.companion.PlannerUiTest"
            android:targetPackage="app.ntucool.synccheck" />
        <instrumentation android:name="app.ntucool.companion.StableUiTest"
            android:targetPackage="app.ntucool.synccheck" />
        <instrumentation android:name="app.ntucool.companion.PreferencesUiTest"
            android:targetPackage="app.ntucool.synccheck" />
        <instrumentation android:name="app.ntucool.companion.WebmailSyncTest"
            android:targetPackage="app.ntucool.synccheck" />
        </manifest>""")
    apk, aligned, signed = [work / name for name in ("base.apk", "aligned.apk", "signed.apk")]
    shutil.copytree(latest / "assets",work / "assets")
    run("node","--experimental-strip-types",ROOT / "android/assets.mjs", work / "assets")
    for script in (ROOT / "android").glob("*.js"):
        if (work / "assets" / script.name).exists():
            shutil.copy2(script,work / "assets" / script.name)
    run(TOOLS / "aapt2", "compile", "--dir", ROOT / "android/res", "-o", work / "resources.zip")
    (work / "generated").mkdir()
    run(TOOLS / "aapt2", "link", "-I", PLATFORM, "--manifest", manifest,
        "--custom-package", "app.ntucool.companion", "--java",work / "generated", "-A", work / "assets", "-o", apk, work / "resources.zip")
    # Swap only the page source and attachment bytes in this temporary build. No fixture
    # code goes into the production APK. The binder, renderer and parsing code are real.
    service = JAVA / "WebmailService.java"
    source = service.read_text()
    for old, new in [("new WebView(this)", "new WebmailSyncTest.Pages(this)"),
                     ("return null;", "return ((WebmailSyncTest.Pages) view).response(request);"),
                     ("request.read(page, url, name)", "WebmailSyncTest.fixtureFile(url, name)")]:
        assert source.count(old) == 1, old
        source = source.replace(old, new)
    (work / service.name).write_text(source)
    # Keep the production submission form and request builder. Replace only
    # Android's cookie provider and physical network in the disposable test APK.
    replacements = {
        "CoolProvider.java": ("content://app.ntucool.companion.cool/", "content://app.ntucool.synccheck.cool/"),
        "HomeworkChannel.java": ("CookieManager.getInstance()::getCookie", "url -> HomeworkTest.USER"),
        "HomeworkView.java": ("CookieManager.getInstance()::getCookie", "url -> HomeworkTest.USER"),
        "CourseTransfer.java": ("new URL(url).openConnection()", "HomeworkTest.connection(new URL(url))"),
        # Provide synthetic HTTPS documents and certificate metadata, retaining the
        # actual WebView, origin checks, foreground adapter and verified activity result.
        "CampusActivity.java": ("WebView view = new WebView(this)", "WebView view = new SignInUiTest.Pages(this)"),
        "AcademicReader.java": ("new WebView(a)", "new SignInUiTest.Pages(a)"),
        "AcademicActivity.java": ("next.read(kind, reportUrl, chinese)", "null"),
    }
    for name, (old, new) in replacements.items():
        source = (JAVA / name).read_text()
        assert source.count(old) == 1, old
        if name in ("CampusActivity.java", "AcademicReader.java"):
            assert source.count("return null;") == 1
            args = "view, req" if name == "CampusActivity.java" else "v, r"
            source = source.replace("return null;", f"return SignInUiTest.response({args});")
        (work / name).write_text(source.replace(old, new))
    classes, dex = work / "classes", work / "dex"
    classes.mkdir()
    dex.mkdir()
    run("java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
        "-source", "8", "-target", "8", "-Xlint:-options", "-classpath",
        os.pathsep.join(map(str, [PLATFORM, *DEPS])), "-d", classes,
        *(p for p in JAVA.glob("*.java") if p != service and p.name not in replacements),
        *work.glob("*.java"), Path(__file__).with_name("HomeworkTest.java"),
        *list((work / "generated").rglob("*.java")), Path(__file__).with_name("WebmailSyncTest.java"),
        Path(__file__).with_name("PreferencesUiTest.java"), Path(__file__).with_name("StableUiTest.java"),
        Path(__file__).with_name("NativeUiTest.java"), Path(__file__).with_name("PlannerUiTest.java"),
        Path(__file__).with_name("SignInUiTest.java"), Path(__file__).with_name("HomeworkUiTest.java"))
    run(TOOLS / "d8", "--release", "--min-api", "26", "--lib", PLATFORM,
        "--output", dex, *DEPS, *classes.rglob("*.class"))
    with zipfile.ZipFile(apk, "a") as z:
        for path in dex.glob("classes*.dex"):
            z.write(path, path.name)
        for path in (latest / "mail-data").rglob("*"):
            if path.is_file():
                z.write(path, path.relative_to(latest / "mail-data"))
    run(TOOLS / "zipalign", "-P", "16", "4", apk, aligned)
    key = work / "test.p12"
    env = dict(os.environ, TEST_PASS=secrets.token_hex(16))
    run("keytool", "-genkeypair", "-keystore", key, "-storepass:env", "TEST_PASS",
        "-alias", "test", "-keyalg", "RSA", "-dname", "CN=Disposable sync test",
        "-validity", "7", "-noprompt", env=env)
    run(TOOLS / "apksigner", "sign", "--ks", key, "--ks-pass", "env:TEST_PASS",
        "--out", signed, aligned, env=env)
    permissions = subprocess.check_output([TOOLS / "aapt", "dump", "permissions", signed], text=True)
    if "uses-permission" in permissions or "package: app.ntucool.synccheck" not in permissions:
        raise ValueError("Test app must remain offline")
    with signed.open("rb") as source, out.open("xb") as dest:
        shutil.copyfileobj(source, dest)
print(out)
