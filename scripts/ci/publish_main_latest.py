#!/usr/bin/env python3
"""Publishes a tested main build to the rolling `main-latest` prerelease. See docs/guides/main-latest.md.

  publish_main_latest.py DIST_DIR      needs gh, GH_TOKEN, GITHUB_REPOSITORY and GITHUB_SHA

The files are uploaded to a draft first and then swapped in whole, so the release never holds files of two builds. An older build never
replaces a newer one. The tag is moved explicitly (editing a release's target leaves an existing tag where it was) and checked afterwards.
"""
import hashlib
import os
import subprocess
import sys
from pathlib import Path

TAG = "main-latest"
STAGING = "main-latest-staging"
PATTERNS = ["BorderLink-*.mrpack", "build-commit.txt", "extras.json", "install-extras.sh"]


class Failed(Exception):
    pass


def run_gh(*args):
    result = subprocess.run(["gh", *args], capture_output=True, text=True)
    return result.returncode, result.stdout.strip(), result.stderr.strip()


def must(gh, *args):
    code, out, err = gh(*args)
    if code:
        raise Failed(f"gh {' '.join(args[:3])} failed: {err}")
    return out


def tag_commit(gh, repo):
    """The commit the published tag points at, or None when there is no tag. Any other error stops the publication."""
    code, out, err = gh("api", f"repos/{repo}/git/ref/tags/{TAG}", "--jq", ".object.sha")
    if code == 0:
        return out
    if "404" in err:
        return None
    raise Failed(f"could not read the {TAG} tag: {err}")


def stale_reason(gh, repo, published, sha):
    """Why publishing `sha` over `published` would go backwards, or None when it may be published."""
    if published is None or published == sha:        # first publication, or repairing this build's own
        return None
    status = must(gh, "api", f"repos/{repo}/compare/{published}...{sha}", "--jq", ".status")
    if status == "ahead":
        return None
    if status == "diverged" and must(gh, "api", f"repos/{repo}/git/ref/heads/main", "--jq", ".object.sha") == sha:
        return None                                  # main was rewritten and this is its tip
    return f"{published[:12]} is already published and {sha[:12]} is {status} of it"


def collect(dist, sha):
    """The files to publish, plus a SHA256SUMS over all of them."""
    files = []
    for pattern in PATTERNS:
        found = sorted((dist / "modpack").glob(pattern))
        if len(found) != 1:
            raise Failed(f"expected exactly one {pattern} in the build, found {len(found)}")
        files.append(found[0])
    built_from = (dist / "modpack" / "build-commit.txt").read_text(encoding="utf-8").strip()
    if built_from != sha:
        raise Failed(f"the artifact was built from {built_from}, not {sha}")
    sums = dist / "SHA256SUMS"
    sums.write_text("".join(f"{hashlib.sha256(f.read_bytes()).hexdigest()}  {f.name}\n" for f in files), encoding="utf-8", newline="\n")
    return files + [sums]


def publish(gh, repo, sha, dist):
    files = collect(dist, sha)
    reason = stale_reason(gh, repo, tag_commit(gh, repo), sha)
    if reason:
        print(f"not publishing: {reason}")
        return False
    notes = f"Rolling build of main at {sha}. build-commit.txt names the commit; SHA256SUMS covers every file."
    gh("release", "delete", STAGING, "--yes")        # left over from a run that died; absent normally
    must(gh, "release", "create", STAGING, "--draft", "--prerelease", "--title", TAG, "--notes", notes, "--target", sha, *map(str, files))
    # From here to the last step there is no published release: downloaders get 404 and retry, never a mixture.
    gh("release", "delete", TAG, "--yes", "--cleanup-tag")
    gh("api", "-X", "DELETE", f"repos/{repo}/git/refs/tags/{TAG}")
    must(gh, "api", "-X", "POST", f"repos/{repo}/git/refs", "-f", f"ref=refs/tags/{TAG}", "-f", f"sha={sha}")
    must(gh, "release", "edit", STAGING, "--tag", TAG, "--draft=false", "--prerelease")

    if tag_commit(gh, repo) != sha:
        raise Failed(f"the {TAG} tag does not point at {sha}")
    published = sorted(must(gh, "release", "view", TAG, "--json", "assets", "--jq", ".assets[].name").splitlines())
    if published != sorted(f.name for f in files):
        raise Failed(f"published assets differ from the build: {published}")
    print(f"published {sha} to {TAG}")
    return True


def main(argv):
    try:
        publish(run_gh, os.environ["GITHUB_REPOSITORY"], os.environ["GITHUB_SHA"], Path(argv[0]))
    except Failed as ex:
        print(f"::error::{ex}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
