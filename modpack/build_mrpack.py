#!/usr/bin/env python3
"""Build the BorderLink Prism modpack (.mrpack, Modrinth format; Prism Launcher imports it directly).

    ./gradlew build                      # produces build/libs/borderlink-<version>.jar
    python3 modpack/build_mrpack.py      # writes modpack/BorderLink-<pack version>.mrpack

Third-party mods are NOT bundled: third-party.json lists exact files, URLs and SHA hashes, which the launcher downloads and
verifies. Only the BorderLink jar and options.txt travel inside the pack. Standard library only; output is deterministic.
"""
import hashlib, json, os, sys, zipfile

PACK_VERSION = "0.1.0-alpha1"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HERE = os.path.join(ROOT, "modpack")


def main():
    jar = sys.argv[1] if len(sys.argv) > 1 else None
    if jar is None:
        props = dict(l.strip().split("=", 1) for l in open(os.path.join(ROOT, "gradle.properties")) if "=" in l and not l.startswith("#"))
        jar = os.path.join(ROOT, "build", "libs", f"borderlink-{props['mod_version']}.jar")
    data = open(jar, "rb").read()
    name = os.path.basename(jar)
    index = {
        "formatVersion": 1, "game": "minecraft", "versionId": PACK_VERSION, "name": "BorderLink",
        "summary": "BorderLink on Forge 1.20.1 with MTR, tuned for local single-player (Apple Silicon friendly).",
        "files": json.load(open(os.path.join(HERE, "third-party.json"))),
        "dependencies": {"minecraft": "1.20.1", "forge": "47.4.28"},
    }
    out = os.path.join(HERE, f"BorderLink-{PACK_VERSION}.mrpack")
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        def add(path, content):
            i = zipfile.ZipInfo(path, (2026, 1, 1, 0, 0, 0)); i.compress_type = zipfile.ZIP_DEFLATED; i.external_attr = 0o644 << 16
            z.writestr(i, content)
        add("modrinth.index.json", json.dumps(index, indent=2) + "\n")
        add("overrides/mods/" + name, data)
        add("overrides/options.txt", "renderDistance:10\nmaxFps:120\n")
    print(out, hashlib.sha256(open(out, "rb").read()).hexdigest())


if __name__ == "__main__":
    main()
