#!/usr/bin/env bash
set -euo pipefail

apk="${1:?Pass the APK}"
minimum="${2:?Pass the minimum Android API level}"
expected_package="${3:?Pass the Android package name}"
report="${4:-android-compatibility.txt}"
sdk_tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
tools_dir="$(cd -- "$(dirname -- "$0")" && pwd)"

python3 "$tools_dir/check_apk.py" "$apk" | tee "$report"
"$sdk_tools/aapt" dump badging "$apk" | tee -a "$report"
grep -Fq "package: name='$expected_package'" "$report"
grep -Fxq "sdkVersion:'$minimum'" "$report"
grep -Fxq "targetSdkVersion:'35'" "$report"
grep -Fq "launchable-activity: name=" "$report"
"$sdk_tools/zipalign" -c -P 16 4 "$apk"
"$sdk_tools/apksigner" verify --min-sdk-version "$minimum" --verbose --print-certs "$apk" | tee -a "$report"
sha256sum "$apk" | tee -a "$report"
