#!/usr/bin/env bash
# Build using Google's SDK tools, the same Vite project and a local release key.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."

sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
tools="$sdk/build-tools/${ANDROID_BUILD_TOOLS:-36.0.0}"
platform="$sdk/platforms/android-36/android.jar"
if [[ -z "$sdk" || ! -r "$platform" || ! -x "$tools/apksigner" ]]; then
  echo "Set ANDROID_HOME to an Android SDK with platforms;android-36 and build-tools;36.0.0." >&2
  exit 1
fi
mkdir -p android/build release
bash android/mail-deps.sh
bash android/records-deps.sh
bash android/pdf-deps.sh
pdf="$PWD/android/build/pdf/pdfbox.jar"
records="$PWD/android/build/records/jsoup-1.18.3.jar"
deps="${NTU_MAIL_LIBS:-$PWD/android/build/mail}"
mail="$deps/android-mail.jar"
activation="$deps/android-activation.jar"
work="$(mktemp -d "$PWD/android/build/compile-XXXXXXXX")"
out="${APK_OUT:-$PWD/release/NTU-One.apk}"
mkdir -p "$work"/{classes,dex,generated,assets}
node_modules/.bin/tsc --noEmit
node_modules/.bin/vite build --mode android --outDir "$work/assets/planner" --target chrome96
APP_TITLE="NTU One" NOTICES_DIR="$work/assets/planner" node scripts/notices.mjs
# The two Android artifacts contain the same EPL license and notices.
{
  printf '\n\nJakarta Mail and Activation for Android 1.6.7 (EPL-2.0)\n'
  printf 'Sources: https://github.com/eclipse-ee4j/mail/tree/1.6.7\n'
  unzip -p "$mail" META-INF/NOTICE.md META-INF/LICENSE.md
  printf '\n\njsoup 1.18.3 (MIT)\nhttps://jsoup.org/\n'
  unzip -p "$records" META-INF/LICENSE
  printf '\n\n'
  cat android/pdf-notices.txt
} >> "$work/assets/planner/notices.txt"
unzip -q android/build/pdf/pdfbox-android-2.0.27.0.aar 'assets/*' -d "$work"
node --experimental-strip-types android/assets.mjs "$work/assets"
cp android/cool-grades.js android/grade-example.mp4 android/cool-login.js android/myntu-login.js android/academic.js android/webmail-folder.js android/webmail-login.js android/webmail-sync.js "$work/assets/"
"$tools/aapt2" compile --dir android/res -o "$work/resources.zip"
"$tools/aapt2" link -I "$platform" --manifest android/AndroidManifest.xml \
    --java "$work/generated" -A "$work/assets" -o "$work/base.apk" "$work/resources.zip"

if command -v javac >/dev/null; then
  compiler=(javac)
else
  compiler=(java -m jdk.compiler/com.sun.tools.javac.Main)
fi
# Keep the installed package, widgets, task intents and private provider from builds
# through code 30. The production namespace differs from the host-test source tree.
mkdir -p "$work/src/app/ntucool/preview"
for source in android/src/app/ntucool/companion/*.java; do
  sed 's/app\.ntucool\.companion/app.ntucool.preview/g' "$source" \
    > "$work/src/app/ntucool/preview/$(basename "$source")"
done
mapfile -d '' -t sources < <(find "$work/src" "$work/generated" -name '*.java' -print0)
"${compiler[@]}" -source 8 -target 8 -encoding UTF-8 -Xlint:-options -classpath "$platform:$mail:$activation:$records:$pdf" \
    -g:none -d "$work/classes" "${sources[@]}"
mapfile -d '' -t classes < <(find "$work/classes" -name '*.class' -print0)
"$tools/d8" --release --min-api 26 --lib "$platform" --output "$work/dex" "$mail" "$activation" "$records" "$pdf" "${classes[@]}"
(cd "$work/dex" && zip -q -0 "$work/base.apk" classes*.dex)
# D8 converts classes. The Android class loader also needs these MIME/transport resources.
unzip -q "$mail" META-INF/mailcap META-INF/javamail.default.providers META-INF/javamail.default.address.map \
    META-INF/javamail.charset.map META-INF/services/javax.mail.Provider -d "$work/mail-data"
unzip -q "$activation" META-INF/mailcap.default META-INF/mimetypes.default -d "$work/mail-data"
(cd "$work/mail-data" && zip -q -r "$work/base.apk" META-INF)
"$tools/zipalign" -P 16 4 "$work/base.apk" "$work/aligned.apk"

# A new private identity is generated only for the first build in a new workspace.
# Provide NTU_SIGNING_DIR to keep the key outside the checkout.
signing="${NTU_SIGNING_DIR:-$PWD/android/signing}"
key="$signing/planner.p12"
pass="$signing/password"
if [[ ! -e "$key" && ! -e "$pass" ]]; then
  mkdir -p "$signing"
  node -e "process.stdout.write(require('node:crypto').randomBytes(36).toString('hex')+'\\n')" > "$pass"
  keytool -genkeypair -alias planner -keyalg RSA -keysize 3072 -sigalg SHA256withRSA \
      -storetype PKCS12 -keystore "$key" -storepass:file "$pass" -validity 14000 \
      -dname "CN=NTU One, O=Independent Student Planner" -noprompt
fi
if [[ ! -s "$key" || ! -s "$pass" ]]; then
  echo "The release signing directory is incomplete. Restore the original key and password." >&2
  exit 1
fi
"$tools/apksigner" sign --ks "$key" --ks-key-alias planner --ks-pass "file:$pass" \
    --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
    --out "$work/signed.apk" "$work/aligned.apk"
"$tools/apksigner" verify --verbose --print-certs "$work/signed.apk"
"$tools/zipalign" -c -P 16 4 "$work/signed.apk"
python3 android/inspect_apk.py "$work/signed.apk" "$tools/aapt"
cp "$work/signed.apk" "$out"
(cd "$(dirname "$out")" && sha256sum "$(basename "$out")" > "$(basename "$out").sha256")
echo "Ready at $out"
