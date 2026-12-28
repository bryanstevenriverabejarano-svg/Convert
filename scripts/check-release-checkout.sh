#!/usr/bin/env bash
# Validate the actual checkout before building or signing an APK. No network or writes.
set -euo pipefail
expected="${1:-}"
[[ "$expected" =~ ^[0-9a-f]{40}$ ]] || { echo "Invalid expected revision" >&2; exit 1; }
[[ "$(git rev-parse --verify HEAD)" == "$expected" ]] || { echo "Unexpected checked-out revision" >&2; exit 1; }
submodules=$(git submodule status --recursive)
[[ -n "$submodules" ]] || { echo "Expected pinned native submodules" >&2; exit 1; }
while IFS= read -r line; do
  [[ "$line" == " "* ]] || { echo "Missing, conflicted or mismatched native submodule" >&2; exit 1; }
done <<< "$submodules"
[[ -z "$(git status --porcelain --untracked-files=normal --ignore-submodules=none)" ]] ||
  { echo "Checkout is not clean; refusing to build/sign" >&2; exit 1; }
echo "Exact clean source revision and recursive native pins verified."
