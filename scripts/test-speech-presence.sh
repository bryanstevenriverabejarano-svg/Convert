#!/usr/bin/env bash
# Independent small host smoke: real Java ONNX Runtime CPU JNI, no Android/phone/TTS/model download at runtime.
set -euo pipefail
cd "$(dirname "$0")/.."
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
fetch() {
  curl -fsSL --retry 3 -o "$3" "$1"
  echo "$2  $3" | sha256sum -c -
}
fetch https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime/1.24.2/onnxruntime-1.24.2.jar \
  f429cc9d64b3bcef00bfac921a6aa231b3c280bee2e55c27f2563035b1a44104 "$work/onnxruntime.jar"
fetch https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.13.2/gson-2.13.2.jar \
  dd0ce1b55a3ed2080cb70f9c655850cda86c206862310009dcb5e5c95265a5e0 "$work/gson.jar"
model=app/src/main/assets/speech-presence/silero_vad_v6_2_3.onnx
echo '1a153a22f4509e292a94e67d6f9b85e8deb25b4988682b7e174c65279d8788e3  '"$model" | sha256sum -c -
# WAV encoding is a pure static method in AudioClipRecorder; its other methods
# import Android media classes. Compile against the preinstalled SDK only.
android_jar="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}/platforms/android-36/android.jar"
test -f "$android_jar" || { echo "Android SDK API 36 not present: $android_jar" >&2; exit 1; }
cp="$work/onnxruntime.jar:$work/gson.jar:$android_jar"
mkdir -p "$work/classes"
javac -encoding UTF-8 -cp "$cp" -sourcepath app/src/main/java -d "$work/classes" scripts/SpeechPresenceHostCheck.java
java -cp "$work/classes:$cp" SpeechPresenceHostCheck --smoke "$model"