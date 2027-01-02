#!/usr/bin/env bash
set -euo pipefail
out=build/npu-android-result
adb install "$out/app-cpuLab-debug.apk"
adb install "$out/app-cpuLab-debug-androidTest.apk"
adb shell am instrument -w salve.lab.npu.cpu.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/emulator-test.txt"
grep -F 'OK (1 test)' "$out/emulator-test.txt"
adb logcat -d -s SALVE_NPU_LAB:I > "$out/emulator-parity.log"

