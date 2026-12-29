#!/usr/bin/env bash
# Android JavaMail 1.6.7, distributed under EPL-2.0. Keep downloaded code out of source control.
set -euo pipefail
cd "$(dirname "$0")/.."
dir="${NTU_MAIL_LIBS:-$PWD/android/build/mail}"
mkdir -p "$dir"
library() {
  local name="$1" checksum="$2" jar="$dir/$1.jar"
  if [[ ! -f "$jar" ]]; then
    local tmp
    tmp="$(mktemp "$dir/.download.XXXXXX")"
    curl --fail --silent --show-error --proto '=https' --max-time 120 \
      "https://repo.maven.apache.org/maven2/com/sun/mail/$name/1.6.7/$name-1.6.7.jar" -o "$tmp"
    echo "$checksum  $tmp" | sha256sum --check -
    mv "$tmp" "$jar"
  fi
  echo "$checksum  $jar" | sha256sum --check -
}
library android-activation 285713b2b549f382f26a57919ecddc4c83d9755737969fb7c006c905322bb253
library android-mail 12c4240aa3a4ccda37c49b4e6b880a797a21e03a4f8c7421a1b51e0db552b79c
