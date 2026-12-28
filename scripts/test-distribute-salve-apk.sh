#!/usr/bin/env bash
# Execute the actual distribution entry point with disposable APKs and fake local/remote tools.
set -euo pipefail
script="$(cd "$(dirname "$0")" && pwd -P)/distribute-salve-apk.sh"
base="$(cd "${TMPDIR:-/tmp}" && pwd -P)"
tmp="$(mktemp -d "$base/salve-distribution-test.XXXXXX")"
cleanup() {
  # Only remove the exact directory allocated above, never any user/project path.
  [[ -n "$tmp" && "$tmp" == "$base"/salve-distribution-test.* && -d "$tmp" && ! -L "$tmp" ]] && rm -rf -- "$tmp"
}
trap cleanup EXIT
cd "$tmp"
mkdir -p bin sdk/build-tools/36.0.0 app/build/outputs/apk/{debug,preview}
printf 'normal-APK-test' > app/build/outputs/apk/debug/app-debug.apk
printf 'preview-APK-test' > app/build/outputs/apk/preview/app-preview.apk
cat > sdk/build-tools/36.0.0/apksigner <<'SH'
#!/usr/bin/env bash
echo 'mock verified certificate'
SH
cat > sdk/build-tools/36.0.0/zipalign <<'SH'
#!/usr/bin/env bash
exit 0
SH
cat > sdk/build-tools/36.0.0/aapt2 <<'SH'
#!/usr/bin/env bash
if [[ "${BAD_IDENTITY:-false}" == true ]]; then
  echo "package: name='wrong.app' versionCode='1'"
  echo "application-label:'wrong'"
elif [[ "$*" == *salve-debug-arm64.apk* ]]; then
  echo "package: name='com.salve.app' versionCode='1'"
  echo "application-label:'Salve'"
else
  echo "package: name='com.salve.app.preview' versionCode='1'"
  echo "application-label:'Salve (prueba)'"
fi
SH
cat > bin/gh <<'SH'
#!/usr/bin/env bash
printf '%s\n' "$*" >> "$GH_LOG"
if [[ "$1 $2" == 'release view' ]]; then
  if [[ "${EXISTING_RELEASE:-true}" == true ]]; then echo "$3"; else exit 1; fi
elif [[ "$1" == api && "$2" == repos/sample/salve/git/ref/heads/main ]]; then
  if [[ "${FAIL_MAIN_LOOKUP:-false}" == true ]]; then exit 1; fi
  echo "${MOCK_MAIN_SHA:-$GITHUB_SHA}"
fi
SH
chmod +x bin/gh sdk/build-tools/36.0.0/*
export PATH="$tmp/bin:$PATH" ANDROID_HOME="$tmp/sdk" GH_LOG="$tmp/gh.log"
export GITHUB_REPOSITORY=sample/salve GITHUB_SHA=0123456789012345678901234567890123456789
export GITHUB_SERVER_URL=https://github.example.invalid
export GITHUB_REF=refs/heads/main GITHUB_EVENT_NAME=push SALVE_MANUAL_PREVIEW=false EXISTING_RELEASE=true

# Normal existing release: no preview build/publish, no release deletion and only its current checksum.
: > "$GH_LOG"
bash "$script" normal
grep -qF 'release view salve-ultima' "$GH_LOG"
grep -qF 'release upload salve-ultima build/distribution/normal/salve-debug-arm64.apk build/distribution/normal/SHA256SUMS.txt' "$GH_LOG"
grep -qF 'api --method PATCH repos/sample/salve/git/refs/tags/salve-ultima' "$GH_LOG"
grep -qF 'release edit salve-ultima' "$GH_LOG"
! grep -qE 'release (delete|create)|salve-hexagon-prueba' "$GH_LOG"
# Release notes may name the old preview, but the actual upload and checksum never include it.
! grep '^release upload' "$GH_LOG" | grep -q 'preview'
(cd build/distribution/normal && sha256sum -c SHA256SUMS.txt)
[[ "$(wc -l < build/distribution/normal/SHA256SUMS.txt)" == 1 ]]
grep -q 'salve-debug-arm64.apk' build/distribution/normal/SHA256SUMS.txt
! grep -q 'preview' build/distribution/normal/SHA256SUMS.txt

# Missing release: create only the normal APK and checksum, no tag/release deletion.
: > "$GH_LOG"
EXISTING_RELEASE=false bash "$script" normal
grep -qF 'release create salve-ultima build/distribution/normal/salve-debug-arm64.apk build/distribution/normal/SHA256SUMS.txt' "$GH_LOG"
! grep '^release create' "$GH_LOG" | grep -q 'salve-preview-arm64.apk build/'
! grep -qF 'release delete' "$GH_LOG"

# A stale main rerun or failed read can query main but must never mutate a release/tag.
: > "$GH_LOG"
if MOCK_MAIN_SHA=abcdefabcdefabcdefabcdefabcdefabcdefabcd bash "$script" normal; then
  echo "stale main publication should fail" >&2; exit 1
fi
grep -qxF 'api repos/sample/salve/git/ref/heads/main --jq .object.sha' "$GH_LOG"
[[ "$(wc -l < "$GH_LOG")" == 1 ]]
: > "$GH_LOG"
if FAIL_MAIN_LOOKUP=true bash "$script" normal; then
  echo "unverified main publication should fail" >&2; exit 1
fi
grep -qxF 'api repos/sample/salve/git/ref/heads/main --jq .object.sha' "$GH_LOG"
[[ "$(wc -l < "$GH_LOG")" == 1 ]]

# The manual preview is local artifact only; no gh call, even if a token is available.
: > "$GH_LOG"
GITHUB_EVENT_NAME=workflow_dispatch SALVE_MANUAL_PREVIEW=true bash "$script" manual-preview
test ! -s "$GH_LOG"
(cd build/distribution/manual-preview && sha256sum -c SHA256SUMS.txt)
grep -q 'salve-preview-arm64.apk' build/distribution/manual-preview/SHA256SUMS.txt

# Deny accidental publication from PR, stale branch, or manual preview selection.
deny() {
  if "$@" >/dev/null 2>&1; then echo "Unexpectedly allowed: $*" >&2; exit 1; fi
  test ! -s "$GH_LOG"
}
: > "$GH_LOG"
deny env GITHUB_EVENT_NAME=pull_request bash "$script" normal
deny env GITHUB_REF=refs/heads/feature bash "$script" normal
deny env GITHUB_EVENT_NAME=workflow_dispatch SALVE_MANUAL_PREVIEW=true bash "$script" normal
deny bash "$script" manual-preview
deny env GITHUB_EVENT_NAME=workflow_dispatch SALVE_MANUAL_PREVIEW=false bash "$script" manual-preview
deny env GITHUB_EVENT_NAME=pull_request bash "$script" hexagon-preview
deny env BAD_IDENTITY=true bash "$script" normal

# The separately dispatched experimental variant cannot touch salve-ultima.
: > "$GH_LOG"
GITHUB_EVENT_NAME=workflow_dispatch bash "$script" hexagon-preview
grep -qF 'release upload salve-hexagon-prueba build/distribution/hexagon-preview/salve-hexagon-arm64.apk build/distribution/hexagon-preview/SHA256SUMS.txt' "$GH_LOG"
! grep -E '^release (upload|edit|create|view)|^api ' "$GH_LOG" | grep -q 'salve-ultima'
! grep -qF 'release delete' "$GH_LOG"
echo "PASS: normal, missing release, stale/unverified main, explicit manual preview, isolated experimental release, wrong event/ref/identity guards"
