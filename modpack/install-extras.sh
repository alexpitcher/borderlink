#!/bin/sh
# Installs the CurseForge-hosted files listed in extras.json into a Prism instance.
# Why separate: the .mrpack format only allows downloads from a few hosts (Modrinth, GitHub, GitLab); these files are CurseForge-only
# and some are all-rights-reserved, so they are fetched from CurseForge's CDN onto your machine and checked against the pinned SHA-256.
# Usage: ./install-extras.sh "/path/to/instance/minecraft"     (Prism: right-click instance > Folder > Minecraft Folder)
# Needs only curl and shasum/sha256sum (both present on macOS and Linux). Safe to re-run.
set -eu
DEST="${1:?usage: install-extras.sh <instance .minecraft folder>}"
HERE="$(cd "$(dirname "$0")" && pwd)"
sha() { if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }
python3 - "$HERE/extras.json" <<'PY' > "${TMPDIR:-/tmp}/bl-extras.tsv" 2>/dev/null || { echo "python3 not found: on macOS run 'xcode-select --install' or edit by hand from extras.json"; exit 1; }
import json,sys
for e in json.load(open(sys.argv[1])): print("\t".join([e["path"], e["url"], e["sha256"]]))
PY
mkdir -p "$DEST/mods"
while IFS="$(printf '\t')" read -r path url sum; do
  target="$DEST/$path"
  if [ -f "$target" ] && [ "$(sha "$target")" = "$sum" ]; then echo "ok (present)  $path"; continue; fi
  echo "downloading   $path"
  curl -fL --retry 3 -o "$target.part" "$url"
  if [ "$(sha "$target.part")" != "$sum" ]; then rm -f "$target.part"; echo "HASH MISMATCH: $path" >&2; exit 1; fi
  mv "$target.part" "$target"
done < "${TMPDIR:-/tmp}/bl-extras.tsv"
echo "done"
