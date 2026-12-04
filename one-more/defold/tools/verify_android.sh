#!/usr/bin/env bash
set -euo pipefail

apk="${1:?Pass the APK}"
sdk="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.0.0"
report="${2:-android-compatibility.txt}"
project="$(cd -- "$(dirname -- "$0")/.." && pwd)"

python3 "$project/../unity/Tools/check_apk.py" "$apk" | tee "$report"
"$sdk/aapt2" dump badging "$apk" | tee -a "$report"
grep -Eq "^package: name='com.onemore.arcade.defoldpreview'" "$report"
grep -Eq "^(minSdkVersion|sdkVersion):'31'$" "$report"
grep -Eq "^targetSdkVersion:'36'$" "$report"
grep -Eq "^launchable-activity: name='com.dynamo.android.DefoldActivity'" "$report"
"$sdk/zipalign" -c -P 16 4 "$apk"
"$sdk/apksigner" verify --min-sdk-version 31 --verbose --print-certs "$apk" | tee -a "$report"
sha256sum "$apk" | tee -a "$report"
