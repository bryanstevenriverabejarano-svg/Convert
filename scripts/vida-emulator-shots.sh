#!/usr/bin/env bash
# Nombre histórico: ejecuta únicamente la comprobación de aislamiento en el emulador
# efímero de CI. No concede permisos, cambia ajustes, captura, lee archivos ni recoge logcat.
set -euo pipefail
out=build/vida-emulator
mkdir -p "$out"
if [[ "${GITHUB_ACTIONS:-}" != true || "${RUNNER_OS:-}" != Linux ]]; then
  echo "Solo se permite este test en el emulador desechable de CI." >&2
  exit 1
fi
mapfile -t serials < <(adb devices | awk '$2=="device" {print $1}')
if [[ ${#serials[@]} -ne 1 || ! "${serials[0]}" =~ ^emulator-[0-9]+$ ]]; then
  echo "Se requiere un único emulador CI, sin dispositivos físicos." >&2
  exit 1
fi
serial="${serials[0]}"
if [[ "$(adb -s "$serial" shell getprop ro.kernel.qemu | tr -d '\r')" != 1 ]]; then
  echo "Destino no identificado como emulador." >&2
  exit 1
fi
adb -s "$serial" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$serial" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$serial" shell am instrument -w -e class salve.presentation.ui.VidaScreenshotDeviceTest \
  com.salve.app.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tee "$out/instrument.txt"
grep -q "OK (1 test)" "$out/instrument.txt"
