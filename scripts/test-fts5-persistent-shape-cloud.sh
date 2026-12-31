#!/usr/bin/env bash
set -euo pipefail
out=build/fts5-cloud-emulator
mkdir -p "$out"
serial="$(adb devices | awk '$1 ~ /^emulator-[0-9]+$/ && $2=="device" { print $1 }')"
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
[[ "$(adb -s "$serial" shell getprop ro.kernel.qemu | tr -d '')" == 1 ]]
{
  git rev-parse HEAD
  adb -s "$serial" shell getprop ro.build.version.release
  adb -s "$serial" shell getprop ro.product.cpu.abilist
  adb -s "$serial" shell cat /proc/meminfo | head -n 2
} | tee "$out/environment.txt"
adb -s "$serial" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$serial" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
classes=salve.core.memory.Fts5OwnerSearchDeviceTest,salve.data.db.CompactArchiveOwnerAuditTest,salve.data.db.CompactArchiveGalaxyTest,salve.data.db.Fts5RoomMigrationRehearsalTest,salve.data.db.Fts5FullContinuityRehearsalTest,salve.data.db.Fts5LegacySchemaRehearsalTest,salve.data.db.Fts5WrapperContinuityTest,salve.data.db.Fts5PersistentShapeDeviceTest,salve.core.MemoryEvidenceDeviceTest,salve.core.memory.MemoryExplorerRepositoryTest
adb -s "$serial" shell am instrument -w -e runMemoryEvidence true -e class "$classes" com.salve.app.test/androidx.test.runner.AndroidJUnitRunner | tee "$out/instrumentation.txt"
grep -Eq 'OK \(19 tests\)' "$out/instrumentation.txt"
! grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed' "$out/instrumentation.txt"
