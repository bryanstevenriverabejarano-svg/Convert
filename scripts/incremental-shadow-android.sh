#!/usr/bin/env bash
set -euo pipefail
out=build/incremental-shadow
mkdir -p "$out"
serial=$(adb devices | awk '$1 ~ /^emulator-/ && $2=="device" {print $1}')
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
[[ "$(adb -s "$serial" shell getprop ro.kernel.qemu | tr -d '\r')" == "1" ]]
adb -s "$serial" install -r app/build/outputs/apk/debug/app-debug.apk | tee "$out/install.txt"
adb -s "$serial" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk | tee -a "$out/install.txt"
adb -s "$serial" shell am instrument -w -e class salve.core.evaluation.IncrementalMemoryShadowDeviceTest com.salve.app.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/test.txt"
adb -s "$serial" logcat -d -s SalveShadowLab:I '*:S' > "$out/metrics.txt"
cat "$out/metrics.txt"
grep -q 'OK (1 test)' "$out/test.txt"
grep -q 'synthetic rows=60001' "$out/metrics.txt"
