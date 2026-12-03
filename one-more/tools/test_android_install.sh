#!/usr/bin/env bash
set -euo pipefail

image="${1:?Pass an SDK system image}"
expected_page_size="${2:?Pass the Android page size}"
apk="${3:-}"
package="${4:-}"
baseline="${5:-}"
launcher="${6:-com.godot.game.GodotApp}"
ready_message="${7:-}"
[[ -n "$apk" && -n "$package" || -n "$baseline" ]]
log_dir=install-logs
avd=one-more-install
adb="$ANDROID_HOME/platform-tools/adb"
export ANDROID_USER_HOME="${RUNNER_TEMP:?}/one-more-android-user"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$log_dir" "$ANDROID_AVD_HOME"

sdkmanager emulator "$image"
printf 'no\n' | avdmanager create avd --force --name "$avd" --package "$image"
emulator="$ANDROID_HOME/emulator/emulator"
"$emulator" -accel-check
df -h "$ANDROID_HOME" "$ANDROID_AVD_HOME"
"$adb" start-server
"$emulator" -avd "$avd" -no-window -noaudio -no-boot-anim -skip-adb-auth \
  -no-snapshot -gpu swiftshader_indirect -partition-size 2048 -memory 5120 -cores 2 > "$log_dir/emulator.log" 2>&1 &
emulator_pid=$!
cleanup() {
  local status=$?
  if ((status != 0)); then
    tail -100 "$log_dir/emulator.log"
    "$adb" devices -l
  fi
  timeout 15s "$adb" logcat -d -t 2000 > "$log_dir/android.log" 2>&1 || true
  if ((status != 0)); then
    grep -E 'Fatal signal|FATAL EXCEPTION|lowmemorykiller|Failed to extract native libraries' "$log_dir/android.log" | tail -35 || true
  fi
  kill "$emulator_pid" 2>/dev/null || true
}
trap cleanup EXIT

for attempt in {1..90}; do
  if [[ "$(timeout 5s "$adb" shell getprop sys.boot_completed 2>/dev/null || true)" == 1 ]]; then
    break
  fi
  kill -0 "$emulator_pid"
  sleep 2
done
[[ "$(timeout 5s "$adb" shell getprop sys.boot_completed)" == 1 ]]
"$adb" shell svc power stayon true
"$adb" shell wm dismiss-keyguard

{
  echo "Android API: $("$adb" shell getprop ro.build.version.sdk)"
  echo "Supported ABIs: $("$adb" shell getprop ro.product.cpu.abilist)"
  echo "Page size: $("$adb" shell getconf PAGE_SIZE)"
  "$adb" shell head -1 /proc/meminfo
} | tee "$log_dir/device.txt"
[[ "$("$adb" shell getconf PAGE_SIZE)" == "$expected_page_size" ]]
grep -Fq arm64-v8a "$log_dir/device.txt"

if [[ -n "$baseline" ]]; then
  timeout 90s "$adb" install --no-streaming "$baseline" 2>&1 | tee "$log_dir/baseline-install.txt" || true
fi

if [[ -z "$apk" ]]; then
  exit 0
fi
timeout 90s "$adb" install --no-streaming "$apk" 2>&1 | tee "$log_dir/install.txt"
grep -Fxq Success "$log_dir/install.txt"
if [[ "$launcher" == auto ]]; then
  component="$(timeout 15s "$adb" shell cmd package resolve-activity --brief \
    -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$package" | tail -n 1 | tr -d '\r')"
  [[ "$component" == "$package/"* ]]
else
  component="$package/$launcher"
fi
timeout 45s "$adb" shell am start -W -n "$component" | tee "$log_dir/launch.txt"
grep -Fxq 'Status: ok' "$log_dir/launch.txt"
if [[ -n "$ready_message" ]]; then
  for attempt in {1..25}; do
    pid="$(timeout 5s "$adb" shell pidof "$package" | tr -d '\r')"
    [[ -n "$pid" ]]
    timeout 8s "$adb" logcat --pid "$pid" -d > "$log_dir/startup.txt"
    if grep -Fq "$ready_message" "$log_dir/startup.txt"; then
      break
    fi
    sleep 3
  done
  grep -Fq "$ready_message" "$log_dir/startup.txt"
fi
sleep 12
"$adb" shell pidof "$package" | tee "$log_dir/game-pid.txt"
