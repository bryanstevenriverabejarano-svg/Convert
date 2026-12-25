#!/usr/bin/env bash
# CI-only replacement for Temurin during the provider incident.
# Official Corretto catalog blob 9ae7f5ebbc9a68b6bbcd1764e4466e1ed01c4027:
# https://github.com/corretto/corretto-downloads/blob/main/latest_links/indexmap_with_checksum.json
# No fallback to a mutable URL or another architecture. Never unpack before SHA-256 succeeds.
set -euo pipefail

version=21.0.13.1.2
case "$(uname -m)" in
  x86_64)
    arch=x64
    expected=2aaa2a9a43143b20ff0b28c8d0da27407b97dc40b160d9a2f60a26965815e948
    ;;
  aarch64|arm64)
    arch=aarch64
    expected=55751c47c7e3be3b33af43ccdcf3a6f4814d308390b7400477594d421bd16a53
    ;;
  *)
    echo 'Unsupported architecture for the pinned CI JDK' >&2
    exit 1
    ;;
esac
: "${RUNNER_TEMP:?Runner temporary directory required}"
: "${GITHUB_OUTPUT:?GitHub output file required}"
work="$(mktemp -d "$RUNNER_TEMP/salve-corretto.XXXXXX")"
archive="$work/amazon-corretto-$version-linux-$arch.tar.gz"
url="https://corretto.aws/downloads/resources/$version/amazon-corretto-$version-linux-$arch.tar.gz"
curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
  --retry 2 --connect-timeout 15 --max-time 180 --output "$archive" "$url"
printf '%s  %s\n' "$expected" "$archive" | sha256sum --check --strict
printf 'archive=%s\n' "$archive" >> "$GITHUB_OUTPUT"
