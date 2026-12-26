# The `main-latest` download

Every push to `main` that passes CI is attached to the `main-latest` prerelease, so a game server can fetch it without a GitHub token.

Base URL: `https://github.com/alexpitcher/borderlink/releases/download/main-latest/`

Files: `build-commit.txt`, `SHA256SUMS`, `BorderLink-<version>.mrpack`, `extras.json`, `install-extras.sh`.

## Downloading

1. Fetch `build-commit.txt` and `SHA256SUMS`, then the files listed in `SHA256SUMS` into the same folder.
2. Run `sha256sum -c SHA256SUMS`. It covers `build-commit.txt`, so a pass means every file belongs to the commit that file names.
3. On a 404 or a checksum failure, discard everything and start again after a minute. A new build is swapped in whole, so there are a few
   seconds with no release, and a download that spans the swap fails the check.

The `main-latest` tag points at the same commit. The tested-build workflow artifact (`borderlink-main-<commit>`, signed-in users, 14
days) remains as a fallback.

## Publishing

`scripts/ci/publish_main_latest.py` uploads to a draft, then replaces the release and moves the tag. It runs one at a time and will not
replace a newer build with an older one. If a run fails after removing the old release, re-run its publish job.
