#!/usr/bin/env python3
"""Optional, client-only HDR profile for the BorderLink pack (issue #29). It is NOT part of the default .mrpack.

    python3 -I modpack/profiles/hdr_profile.py --resolve                      # (network) re-pin hdr-experimental.json from Modrinth, hash-checked
    python3 -I modpack/profiles/hdr_profile.py --check "<instance>/minecraft" # (offline) are the installed jars exactly the pinned files?

The profile adds three jars on top of the default pack (Oculus 1.8.0 and Embeddium 0.3.31 are already in it): the HDR Mod, Cubes Without Borders
(borderless fullscreen) and Architectury API (an HDR Mod dependency). Every file is pinned to a Modrinth version and its SHA-1/SHA-512, so the profile
stays Modrinth-only like the rest of the pack. The HDR-patched shaderpack is not a Modrinth file and its licence forbids redistribution, so it is only
described in the JSON (source commit, archive hash), never fetched or bundled. Standard library only.
"""
import hashlib, json, os, sys, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
PROFILE = os.path.join(HERE, "hdr-experimental.json")
# (Modrinth project slug, version id, why it is here)
PINS = [
    ("rrtt217-s-hdr-mod", "waFqZxfE", "HDR output on Windows via OpenGL-to-DXGI interop; requires earlyWindowControl=false"),
    ("cubes-without-borders", "goWapNEn", "borderless fullscreen, as in the maintainer's working setup; whether HDR needs it in fullscreen is untested (see docs/audit/hdr-shader-matrix-29.md)"),
    ("architectury-api", "1MKTLiiG", "required by the HDR Mod"),
]


def get(url):
    return json.load(urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "borderlink-modpack-resolver"})))


def resolve():
    files = []
    for slug, vid, why in PINS:
        v = get(f"https://api.modrinth.com/v2/version/{vid}")
        if v["project_id"] != get(f"https://api.modrinth.com/v2/project/{slug}")["id"]:
            raise SystemExit(f"{slug}: version {vid} belongs to a different project")
        if "1.20.1" not in v["game_versions"] or "forge" not in v["loaders"]:
            raise SystemExit(f"{slug} {v['version_number']}: not tagged Minecraft 1.20.1 / Forge ({v['game_versions']}, {v['loaders']})")
        f = [x for x in v["files"] if x["primary"]][0]
        files.append({"project": slug, "version": v["version_number"], "version_id": vid, "why": why, "path": "mods/" + f["filename"],
                      "hashes": {"sha1": f["hashes"]["sha1"], "sha512": f["hashes"]["sha512"]}, "downloads": [f["url"]], "fileSize": f["size"],
                      "env": {"client": "required", "server": "unsupported"},
                      "required_dependencies": [d["project_id"] for d in v["dependencies"] if d["dependency_type"] == "required"]})
    doc = {
        "_comment": "Experimental, client-only HDR profile for issue #29. Not in the default .mrpack. Re-pin with `hdr_profile.py --resolve`; verify an instance with `--check`.",
        "requires_default_pack_files": ["oculus 1.20.1-1.8.0", "embeddium 0.3.31+mc1.20.1", "cloth-config 11.1.165+forge (required by the HDR Mod)"],
        "files": files,
        "settings": [
            {"file": "config/fml.toml", "key": "earlyWindowControl", "value": False, "why": "the HDR Mod crashes at start-up with Forge's early window (measured: crash report 2026-12-13 17:29:35) and then auto-disables it"},
            {"file": "config/hdr_mod.toml", "key": "enableHDR", "value": True},
            {"file": "config/oculus.properties", "key": "shaderPack", "value": "ComplementaryReimagined-HDR", "why": "only meaningful if the shaderpack below is installed by hand"},
        ],
        "shaderpack": {
            "name": "Complementary Reimagined, HDR fork",
            "source": "https://github.com/rrtt217/ComplementaryReimagined-hdr",
            "branch": "hdr-clean",
            "commit": "57cfcd26b72049da6800490d2ebedd0a8ec303d0",
            "archive": "https://github.com/rrtt217/ComplementaryReimagined-hdr/archive/57cfcd26b72049da6800490d2ebedd0a8ec303d0.zip",
            "archive_sha256": "f0e84fd8fb598ee892cbfbb7f626666532cdefeba53bbdea7ec76ec3215db11f",
            "archive_bytes": 611303,
            "install": "extract the CONTENTS of the archive's top folder into <instance>/minecraft/shaderpacks/ComplementaryReimagined-HDR/ (Oculus does not read the zip's nested folder)",
            "licence": "Complementary License Agreement 1.7, which forbids redistributing the pack: documented, not bundled, not fetched by any script here",
            "bundled": False,
        },
    }
    with open(PROFILE, "w", newline="\n", encoding="utf-8") as fh:
        json.dump(doc, fh, indent=2)
        fh.write("\n")
    print(f"pinned {len(files)} files to {PROFILE}")


def check(mc):
    doc = json.load(open(PROFILE, encoding="utf-8"))
    bad = 0
    for f in doc["files"]:
        path = os.path.join(mc, f["path"])
        if not os.path.isfile(path):
            print(f"MISSING  {f['path']}")
            bad += 1
            continue
        b = open(path, "rb").read()
        ok = len(b) == f["fileSize"] and hashlib.sha1(b).hexdigest() == f["hashes"]["sha1"] and hashlib.sha512(b).hexdigest() == f["hashes"]["sha512"]
        print(("OK       " if ok else "MISMATCH ") + f["path"] + f"  ({len(b):,} bytes)")
        bad += 0 if ok else 1
    raise SystemExit(1 if bad else 0)


if __name__ == "__main__":
    if "--resolve" in sys.argv:
        resolve()
    elif "--check" in sys.argv and len(sys.argv) > sys.argv.index("--check") + 1:
        check(sys.argv[sys.argv.index("--check") + 1])
    else:
        raise SystemExit(__doc__)
