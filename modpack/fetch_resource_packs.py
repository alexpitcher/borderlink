#!/usr/bin/env python3
"""Download the resource packs pinned in modpack/third-party.json into a directory, verifying each SHA-1.

Used by CI to reproduce #255 (the texture atlas NPE) against the real packs. Standard library only.
Usage: python3 modpack/fetch_resource_packs.py <destination-dir>

It also adds BorderLink's own first-run packs and writes <destination-dir>/../atlas_pack_order.json: the resource pack ids in the order
the shipped options.txt lists them.

Exits non-zero if any download fails or any file's SHA-1 differs from the pinned value, so a bad or
changed pack fails the job instead of quietly reproducing (or hiding) the bug.
"""
import hashlib
import json
import os
import shutil
import subprocess
import sys
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))


def sha1_of(path):
    h = hashlib.sha1()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def write_order(dest, third_party):
    """The order build_mrpack.py puts in options.txt. BorderLink's own first-run packs are built and copied in."""
    import build_mrpack

    own = build_mrpack.default_on_packs()
    subprocess.run([sys.executable, os.path.join(HERE, "..", "scripts", "packs", "build_zips.py")], check=True)
    for name in own:
        shutil.copy(os.path.join(HERE, "..", "build", "resourcepacks", name), os.path.join(dest, name))
    order = ["vanilla", "mod_resources"] + ["file/" + n for n in third_party + own]
    with open(os.path.join(dest, "..", "atlas_pack_order.json"), "w", encoding="utf-8") as f:
        json.dump(order, f, indent=2)


def main(dest):
    with open(os.path.join(HERE, "third-party.json"), encoding="utf-8") as f:
        entries = json.load(f)
    packs = [e for e in entries if e.get("path", "").startswith("resourcepacks/")]
    if not packs:
        sys.exit("no resource packs listed in third-party.json")
    os.makedirs(dest, exist_ok=True)
    failures = []
    for e in packs:
        name = os.path.basename(e["path"])
        want = e["hashes"]["sha1"]
        target = os.path.join(dest, name)
        if os.path.exists(target) and sha1_of(target) == want:
            continue
        url = e["downloads"][0]
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "borderlink-ci/1.0"})
            with urllib.request.urlopen(req, timeout=120) as r, open(target + ".part", "wb") as out:
                out.write(r.read())
        except Exception as ex:  # report every failure, then fail once at the end
            failures.append(f"{name}: download failed: {ex}")
            continue
        got = sha1_of(target + ".part")
        if got != want:
            os.remove(target + ".part")
            failures.append(f"{name}: sha1 {got} != pinned {want}")
            continue
        os.replace(target + ".part", target)
    write_order(dest, [os.path.basename(e["path"]) for e in packs])
    print(f"resource packs: {len(packs)} pinned, {len(packs) - len(failures)} present and verified")
    for line in failures:
        print("FAILED", line)
    if failures:
        sys.exit(1)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
