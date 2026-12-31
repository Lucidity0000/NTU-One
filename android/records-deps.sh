#!/usr/bin/env bash
# jsoup is used only as a local document parser. All network access is owned by the app.
set -euo pipefail
cd "$(dirname "$0")/.."
dir="$PWD/android/build/records"
mkdir -p "$dir"
jar="$dir/jsoup-1.18.3.jar"
sum=5be1ccd3228ae5fd6eed1bd6d827bac2bc65b91c20e9957d16ea65f739f15302
if [[ ! -f "$jar" ]]; then
  file="$(mktemp "$dir/.download.XXXXXXXX")"
  curl --fail --silent --show-error --proto '=https' --max-time 100 \
    https://repo.maven.apache.org/maven2/org/jsoup/jsoup/1.18.3/jsoup-1.18.3.jar -o "$file"
  echo "$sum  $file" | sha256sum --check -
  mv "$file" "$jar"
fi
echo "$sum  $jar" | sha256sum --check -
