#!/usr/bin/env bash
# Pure Java text extraction on Android 8–14. The parser runs only inside an isolated service.
set -euo pipefail
cd "$(dirname "$0")/.."
dir="$PWD/android/build/pdf"
mkdir -p "$dir"
aar="$dir/pdfbox-android-2.0.27.0.aar"
sum=30277f879cfd571db2a137582c95516a0d4ea6778e945519bc58ca93d57d88c7
if [[ ! -f "$aar" ]]; then
  download="$(mktemp "$dir/.download.XXXXXXXX")"
  curl --fail --silent --show-error --proto '=https' --max-time 120 \
    https://repo.maven.apache.org/maven2/com/tom-roush/pdfbox-android/2.0.27.0/pdfbox-android-2.0.27.0.aar -o "$download"
  echo "$sum  $download" | sha256sum --check -
  mv "$download" "$aar"
fi
echo "$sum  $aar" | sha256sum --check -
# Use only the parser and its character maps. No PDF signing or encryption providers.
classes="$(mktemp "$dir/.classes.XXXXXXXX")"
unzip -p "$aar" classes.jar > "$classes"
mv "$classes" "$dir/pdfbox.jar"
