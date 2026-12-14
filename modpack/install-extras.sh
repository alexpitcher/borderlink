#!/bin/sh
# Installs the CurseForge-hosted files listed in extras.json into a Prism instance.
# Why separate: the .mrpack format only allows downloads from a few hosts (Modrinth, GitHub, GitLab); these files are CurseForge-only
# and some are all-rights-reserved, so they are fetched from CurseForge's CDN onto your machine and checked against the pinned SHA-256.
# Usage: ./install-extras.sh [--server] "/path/to/instance/minecraft"     (Prism: right-click instance > Folder > Minecraft Folder)
# --server: target is a dedicated server; skips files whose "server" in extras.json is "unsupported" (they crash a dedicated server).
# Needs only curl and shasum/sha256sum (both present on macOS and Linux). Safe to re-run.
set -eu
SIDE=client
if [ "${1:-}" = "--server" ]; then SIDE=server; shift; fi
DEST="${1:?usage: install-extras.sh [--server] <instance .minecraft folder>}"
HERE="$(cd "$(dirname "$0")" && pwd)"
sha() { if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }
python3 - "$HERE/extras.json" "$SIDE" <<'PY' > "${TMPDIR:-/tmp}/bl-extras.tsv" || { echo "python3 not found: on macOS run 'xcode-select --install' or edit by hand from extras.json"; exit 1; }
import json,sys
for e in json.load(open(sys.argv[1])):
    if sys.argv[2] == "server" and e["server"] == "unsupported": print("skipped (client-only) " + e["path"], file=sys.stderr); continue
    print("\t".join([e["path"], e["url"], e["sha256"]]))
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
