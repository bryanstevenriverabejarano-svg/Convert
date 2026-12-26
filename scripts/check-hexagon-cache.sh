#!/usr/bin/env bash
# The manifest covers exactly the two expected native libraries.  It detects
# incomplete/corrupt cache entries; trusted main + an exact inputs key establish
# the cache's scope, not the manifest alone.
set -euo pipefail
mode="${1:?expected record or verify}"
dir="${2:?expected native output directory}"
[[ -d "$dir" && ! -L "$dir" ]]
cd "$dir"
files=(libggml-hexagon.so libggml-htp-v75.so)
for file in "${files[@]}"; do
  [[ -f "$file" && ! -L "$file" && -s "$file" ]]
done
case "$mode" in
  record)
    [[ ! -L SHA256SUMS ]]
    sha256sum "${files[@]}" > SHA256SUMS
    ;;
  verify)
    [[ -f SHA256SUMS && ! -L SHA256SUMS && -s SHA256SUMS ]]
    # Compare a freshly computed manifest, rather than evaluating paths supplied
    # by restored metadata.  Missing, extra or altered entries are rejected.
    actual=$(sha256sum "${files[@]}")
    printf '%s\n' "$actual" | diff -u SHA256SUMS -
    ;;
  *) echo "Unsupported mode: $mode" >&2; exit 2 ;;
esac
