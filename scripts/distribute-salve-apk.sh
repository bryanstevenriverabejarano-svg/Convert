#!/usr/bin/env bash
# Package exactly one intended variant. Existing rolling releases retain their identity and unrelated assets.
set -euo pipefail

mode="${1:-}"
event="${GITHUB_EVENT_NAME:-}"
ref="${GITHUB_REF:-}"
manual="${SALVE_MANUAL_PREVIEW:-false}"
case "$mode" in
  normal)
    [[ "$ref" == refs/heads/main && ( "$event" == push || ( "$event" == workflow_dispatch && "$manual" != true ) ) ]]       || { echo "Normal publication requires main and a normal request" >&2; exit 1; }
    variant=debug
    package=com.salve.app
    label=Salve
    filename=salve-debug-arm64.apk
    tag=salve-ultima
    ;;
  manual-preview)
    [[ "$event" == workflow_dispatch && "$ref" == refs/heads/main && "$manual" == true ]]       || { echo "Emergency preview requires explicit manual selection on main" >&2; exit 1; }
    variant=preview
    package=com.salve.app.preview
    label='Salve (prueba)'
    filename=salve-preview-arm64.apk
    ;;
  hexagon-preview)
    [[ "$event" == workflow_dispatch ]]       || { echo "Experimental preview requires a manual dispatch" >&2; exit 1; }
    variant=preview
    package=com.salve.app.preview
    label='Salve (prueba)'
    filename=salve-hexagon-arm64.apk
    tag=salve-hexagon-prueba
    ;;
  *) echo "Unknown distribution mode" >&2; exit 1 ;;
esac

apk="app/build/outputs/apk/$variant/app-$variant.apk"
dist="build/distribution/$mode"
tools="${ANDROID_HOME:?Android SDK missing}/build-tools/36.0.0"
test -s "$apk"
mkdir -p "$dist"
cp "$apk" "$dist/$filename"
"$tools/apksigner" verify --verbose --print-certs "$dist/$filename" > "$dist/$filename.signing.txt"
"$tools/aapt2" dump badging "$dist/$filename" > "$dist/$filename.badging.txt"
grep -qF "package: name='$package' " "$dist/$filename.badging.txt"
grep -qxF "application-label:'$label'" "$dist/$filename.badging.txt"
"$tools/zipalign" -c -P 16 -v 4 "$dist/$filename"
# Only hash the newly built APK; historical preview assets must not masquerade as current.
(cd "$dist" && sha256sum "$filename" > SHA256SUMS.txt)

if [[ "$mode" == manual-preview ]]; then
  echo "Emergency preview verified; distribute exclusively as a separate Actions artifact."
  exit 0
fi

repo="${GITHUB_REPOSITORY:?Repository missing}"
sha="${GITHUB_SHA:?Commit missing}"
[[ "$repo" =~ ^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$ && "$sha" =~ ^[0-9a-f]{40}$ ]]
short="${sha::7}"
if [[ "$mode" == normal ]]; then
  # A manually rerun old main workflow must not replace the current rolling release.
  # Fail closed if GitHub cannot confirm the exact current main commit.
  current_main=$(gh api "repos/$repo/git/ref/heads/main" --jq .object.sha)
  [[ "$current_main" == "$sha" ]] || { echo "main advanced or could not be verified; refusing stale normal publication" >&2; exit 1; }
  title="Salve · última versión ($short)"
  latest=(--latest --prerelease=false)
  notes="Salve normal compilada desde main ($short) el $(date -u '+%Y-%m-%d %H:%M') UTC.

- **salve-debug-arm64.apk**: actualización normal (app «Salve», com.salve.app).
- Si permanece **salve-preview-arm64.apk** de una publicación antigua, es histórica: no se recompila ni actualiza aquí y no figura en el SHA256SUMS actual.
- Para una preview de emergencia, usa Actions → Publicar APK de Salve → Run workflow → preview; se entrega como artefacto separado.

Instala el APK normal directamente. Las pruebas están en Android tests and APK."
else
  title="Salve · prueba NPU Hexagon ($short)"
  latest=(--prerelease --latest=false)
  notes="APK experimental manual con NPU Hexagon v75 ($short), app com.salve.app.preview. No es la versión normal; salve-ultima permanece independiente."
fi

# Never delete/recreate a release or tag. Update exactly its rolling APK and checksum;
# unrelated assets (including any old normal preview) remain intact.
if existing=$(gh release view "$tag" --repo "$repo" --json tagName --jq .tagName); then
  [[ "$existing" == "$tag" ]] || { echo "Unexpected release tag" >&2; exit 1; }
  gh release upload "$tag" "$dist/$filename" "$dist/SHA256SUMS.txt" --repo "$repo" --clobber
  # The existing rolling tag must point to the tested commit, not the old release revision.
  gh api --method PATCH "repos/$repo/git/refs/tags/$tag" -f sha="$sha" -F force=true >/dev/null
  gh release edit "$tag" --repo "$repo" --target "$sha" "${latest[@]}" --title "$title" --notes "$notes"
else
  gh release create "$tag" "$dist/$filename" "$dist/SHA256SUMS.txt"     --repo "$repo" --target "$sha" "${latest[@]}" --title "$title" --notes "$notes"
fi
echo "Publicada: ${GITHUB_SERVER_URL:-https://github.com}/$repo/releases/download/$tag/$filename"
