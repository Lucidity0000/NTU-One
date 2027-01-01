"""Build a disposable Android instrumentation APK using installed SDK and pinned mail jars.

    python3 android/test/build_vault_test.py /path/to/new-vault-test.apk
    adb install --no-incremental /path/to/new-vault-test.apk
    adb shell am instrument -w app.ntucool.vaultcheck/app.ntucool.companion.MailVaultTest
    adb shell am instrument -w app.ntucool.vaultcheck/app.ntucool.companion.PdfPreviewTest
    adb shell am instrument -w app.ntucool.vaultcheck/app.ntucool.companion.MailPreviewTest
    adb uninstall app.ntucool.vaultcheck

Expect 'vault=PASS', 'savedMail=PASS', 'coolVault=PASS', 'pdf=PASS' and 'attachments=PASS'. The test app has no permissions. It never contacts a server.
Each build gets a new temporary signing identity. Uninstall the previous test before reinstalling.
"""
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZIP_STORED, ZipFile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "android/src/app/ntucool/companion"
SDK = Path(os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or ".")
TOOLS = SDK / "build-tools" / os.getenv("ANDROID_BUILD_TOOLS", "36.0.0")
PLATFORM = SDK / "platforms/android-36/android.jar"
DEPS = Path(os.getenv("NTU_MAIL_LIBS", ROOT / "android/build/mail"))
MAIL, ACTIVATION = (DEPS / ("android-" + name + ".jar") for name in ["mail", "activation"])
PARSER = ROOT / "android/build/records/jsoup-1.18.3.jar"
PDF = ROOT / "android/build/pdf/pdfbox.jar"
if len(sys.argv) != 2:
    raise SystemExit("Supply a new APK path as the only argument.")
out = Path(sys.argv[1]).resolve()
if out.exists() or out.suffix != ".apk" or not out.parent.is_dir():
    raise SystemExit("Choose an unused .apk destination in an existing directory.")
subprocess.run(["bash", "android/records-deps.sh"], cwd=ROOT, check=True)
subprocess.run(["bash", "android/pdf-deps.sh"], cwd=ROOT, check=True)
if not all(p.is_file() for p in [MAIL, ACTIVATION, PLATFORM, TOOLS / "aapt2"]):
    raise SystemExit("Set ANDROID_HOME and install the Android SDK and the project's mail jars.")


def run(*args, env=None):
    subprocess.run(args, check=True, env=env)


with TemporaryDirectory(dir=out.parent) as scratch:
    work = Path(scratch)
    classes, dex = work / "classes", work / "dex"
    classes.mkdir()
    dex.mkdir()
    apk, aligned, signed = [work / name for name in ["base.apk", "aligned.apk", "signed.apk"]]
    manifest = work / "AndroidManifest.xml"
    manifest.write_text("""<manifest xmlns:android="http://schemas.android.com/apk/res/android"
        package="app.ntucool.vaultcheck" android:versionCode="1" android:versionName="test">
        <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36" />
        <application android:allowBackup="false" android:label="Offline login storage test">
            <service android:name="app.ntucool.companion.PdfSearchService" android:process=":pdfsearch"
                android:exported="false" android:isolatedProcess="true" />
            <activity android:name="app.ntucool.companion.PdfPreviewTest$Host" android:exported="false"
                android:theme="@style/Theme.Planner"
                android:screenOrientation="portrait" />
            <activity android:name="app.ntucool.companion.MailPreviewTest$Host" android:exported="false"
                android:theme="@style/Theme.Planner"
                android:screenOrientation="portrait" />
            <provider android:authorities="app.ntucool.vaultcheck.reader" android:exported="false"
                android:process=":campus" android:name="app.ntucool.companion.MailVaultTest$CampusReader" />
        </application>
        <instrumentation android:name="app.ntucool.companion.PdfPreviewTest"
            android:targetPackage="app.ntucool.vaultcheck" />
        <instrumentation android:name="app.ntucool.companion.MailPreviewTest"
            android:targetPackage="app.ntucool.vaultcheck" />
        <instrumentation android:name="app.ntucool.companion.MailVaultTest"
            android:targetPackage="app.ntucool.vaultcheck" />
    </manifest>""")
    # Use the same themes, icons and shared screen classes as the planner. The fixture
    # manifest still exposes only the offline test hosts and grants no permissions.
    generated = work / "generated"
    generated.mkdir()
    subprocess.run(["node", "--experimental-strip-types", "android/assets.mjs", work / "assets"],
                   cwd=ROOT, check=True)
    run(TOOLS / "aapt2", "compile", "--dir", ROOT / "android/res", "-o", work / "resources.zip")
    run(TOOLS / "aapt2", "link", "-I", PLATFORM, "--manifest", manifest,
        "--custom-package", "app.ntucool.companion", "--java", generated,
        "-A", work / "assets", "-o", apk, work / "resources.zip")
    run("java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
        "-source", "8", "-target", "8", "-Xlint:-options", "-classpath",
        os.pathsep.join(map(str, [PLATFORM, MAIL, ACTIVATION, PARSER, PDF])), "-d", classes,
        *generated.rglob("*.java"), *SRC.glob("*.java"),
        Path(__file__).resolve().with_name("PdfPreviewTest.java"),
        Path(__file__).resolve().with_name("MailPreviewTest.java"),
        Path(__file__).resolve().with_name("MailVaultTest.java"))
    run(TOOLS / "d8", "--release", "--min-api", "26", "--lib", PLATFORM,
        "--output", dex, MAIL, ACTIVATION, PARSER, PDF, *classes.rglob("*.class"))
    with ZipFile(apk, "a", ZIP_STORED) as archive:
        for item in dex.glob("classes*.dex"):
            archive.write(item, item.name)
        with ZipFile(PDF.with_name("pdfbox-android-2.0.27.0.aar")) as lib:
            for name in lib.namelist():
                if name.startswith("assets/") and not name.endswith("/"):
                    archive.writestr(name, lib.read(name))
        for jar in [MAIL, ACTIVATION]:
            with ZipFile(jar) as lib:
                for key in lib.namelist():
                    if key.startswith(("META-INF/javamail.", "META-INF/mailcap", "META-INF/services/")):
                        archive.writestr(key, lib.read(key))
    run(TOOLS / "zipalign", "-P", "16", "4", apk, aligned)
    env = {**os.environ, "VAULT_TEST_STORE_PASSWORD": secrets.token_urlsafe(32)}
    key = work / "temporary.p12"
    run("keytool", "-genkeypair", "-alias", "offline", "-keyalg", "RSA", "-keysize", "2048",
        "-storetype", "PKCS12", "-keystore", key, "-storepass:env", "VAULT_TEST_STORE_PASSWORD",
        "-dname", "CN=Disposable offline vault test", "-validity", "7", "-noprompt", env=env)
    run(TOOLS / "apksigner", "sign", "--ks", key, "--ks-pass", "env:VAULT_TEST_STORE_PASSWORD",
        "--v4-signing-enabled", "false", "--out", signed, aligned, env=env)
    run(TOOLS / "apksigner", "verify", signed)
    permissions = subprocess.check_output([TOOLS / "aapt", "dump", "permissions", signed], text=True)
    if "uses-permission" in permissions or "package: app.ntucool.vaultcheck" not in permissions:
        raise SystemExit("Unexpected package or permissions")
    with signed.open("rb") as source, out.open("xb") as destination:
        shutil.copyfileobj(source, destination)
print("Created offline mail storage test", out)
