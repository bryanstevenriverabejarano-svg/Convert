#!/usr/bin/env bash
set -euo pipefail
out=build/adaptive-cache-cloud
mkdir -p "$out"
serial="$(adb devices | awk '$1 ~ /^emulator-[0-9]+$/ && $2=="device" { print $1 }')"
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
[[ "$(adb -s "$serial" shell getprop ro.kernel.qemu | tr -d '
')" == 1 ]]
{
  git rev-parse HEAD
  adb -s "$serial" shell getprop ro.build.version.release
  adb -s "$serial" shell getprop ro.product.cpu.abilist
  adb -s "$serial" shell cat /proc/meminfo | head -n 2
} | tee "$out/environment.txt"
adb -s "$serial" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$serial" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
classes=salve.core.memory.AdaptiveArchiveCacheAndroidTest
adb -s "$serial" logcat -c
adb -s "$serial" shell am instrument -w -e class "$classes" com.salve.app.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/instrumentation.txt"
grep -Eq 'OK \(2 tests\)' "$out/instrumentation.txt"
! grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$out/instrumentation.txt"

adb -s "$serial" logcat -d -s SalveAdaptiveArchiveBench:I '*:S' | tee "$out/bench.txt"
test "$(grep -c 'policy=' "$out/bench.txt")" -eq 20
