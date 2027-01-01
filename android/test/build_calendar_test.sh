#!/usr/bin/env bash
# Build only the disposable device test. The test creates a new LOCAL calendar and removes it afterwards.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
cd "$root"
dest="$1"
[[ "$dest" == *.apk && ! -e "$dest" ]]
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
tools="$ANDROID_HOME/build-tools/36.0.0"
platform="$ANDROID_HOME/platforms/android-36/android.jar"
src=android/src/app/ntucool/companion
parser=android/build/records/jsoup-1.18.3.jar
mkdir "$work/classes" "$work/dex"
cat > "$work/AndroidManifest.xml" <<'END'
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="app.ntucool.calcheck" android:versionCode="1" android:versionName="test">
    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36"/>
    <uses-permission android:name="android.permission.READ_CALENDAR"/>
    <uses-permission android:name="android.permission.WRITE_CALENDAR"/>
    <application android:allowBackup="false" android:label="Calendar provider test"/>
    <instrumentation android:name="app.ntucool.companion.CalendarProviderTest"
        android:targetPackage="app.ntucool.calcheck"/>
</manifest>
END
"$tools/aapt2" link -I "$platform" --manifest "$work/AndroidManifest.xml" -o "$work/base.apk"
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -source 8 -target 8 -Xlint:-options -sourcepath android/src -classpath "$platform:$parser" \
    -d "$work/classes" "$src"/{Board,GradePlan,GradeStats,TermDates,GoogleStore,GoogleDates}.java android/test/CalendarProviderTest.java
"$tools/d8" --release --min-api 26 --lib "$platform" --output "$work/dex" "$parser" "$work"/classes/app/ntucool/companion/*.class
(cd "$work/dex" && zip -q "$work/base.apk" classes*.dex)
"$tools/zipalign" -P 16 4 "$work/base.apk" "$work/aligned.apk"
TEST_PASS=$(openssl rand -hex 16)
export TEST_PASS
keytool -genkeypair -keystore "$work/disposable.p12" -storepass:env TEST_PASS \
    -alias offline -keyalg RSA -dname "CN=Calendar test" -validity 7 -noprompt
"$tools/apksigner" sign --ks "$work/disposable.p12" --ks-pass env:TEST_PASS --out "$dest" "$work/aligned.apk"
"$tools/aapt" dump permissions "$dest"
