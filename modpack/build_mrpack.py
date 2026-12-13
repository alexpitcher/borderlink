#!/usr/bin/env python3
"""Build the BorderLink Prism modpack (.mrpack, Modrinth format; Prism Launcher imports it directly).

    python3 modpack/build_mrpack.py --resolve   # (network) re-pin pack.json into third-party.json
    ./gradlew build                      # produces build/libs/borderlink-<version>.jar
    python3 modpack/build_mrpack.py      # writes modpack/BorderLink-<pack version>.mrpack

Third-party mods are NOT bundled: third-party.json lists exact files, URLs and SHA hashes, which the launcher downloads and
verifies. Only the BorderLink jar and options.txt travel inside the pack. Standard library only; output is deterministic.
"""
import hashlib, json, os, sys, zipfile

PACK_VERSION = "0.1.0-alpha1"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HERE = os.path.join(ROOT, "modpack")


def resolve():
    """Network step: turn pack.json into exact files + hashes (third-party.json). Fails on any missing version or hash mismatch.
    An entry is one of: a Modrinth project + version number (or version_id; any_game_version for packs whose file is not tagged
    1.20.1), or {"index": "<project>/<version id>", "path": ...} taken from the hash-pinned file list of a Modrinth modpack."""
    import urllib.request
    def get(u):
        return json.load(urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "borderlink-modpack-resolver"})))
    indexes = {}
    def index_of(ref):
        if ref not in indexes:
            import io
            proj, vid = ref.split("/")
            v = get(f"https://api.modrinth.com/v2/project/{proj}/version/{vid}")
            raw = urllib.request.urlopen(urllib.request.Request(v["files"][0]["url"], headers={"User-Agent": "borderlink-modpack-resolver"})).read()
            indexes[ref] = {f["path"]: f for f in json.loads(zipfile.ZipFile(io.BytesIO(raw)).read("modrinth.index.json"))["files"]}
        return indexes[ref]
    out = []
    for e in json.load(open(os.path.join(HERE, "pack.json")))["entries"]:
        if "index" in e:
            f = index_of(e["index"]).get(e["path"])
            if f is None:
                raise SystemExit(f"{e['index']}: no file {e['path']}")
            out.append({"path": f["path"], "hashes": {"sha1": f["hashes"]["sha1"], "sha512": f["hashes"]["sha512"]},
                        "env": {"client": "required", "server": "unsupported"}, "downloads": [f["downloads"][0]], "fileSize": f["fileSize"],
                        "_requires": [], "_plan": e["plan"]})
            continue
        if "version_id" in e:
            vs = [get(f"https://api.modrinth.com/v2/project/{e['slug']}/version/{e['version_id']}")]
        else:
            q = ("" if e.get("any_game_version") else "game_versions=%5B%221.20.1%22%5D") + ("&loaders=%5B%22" + e.get("loader", "forge") + "%22%5D" if e["kind"] == "mod" else "")
            vs = [v for v in get(f"https://api.modrinth.com/v2/project/{e['slug']}/version?{q}") if v["version_number"] == e["version"]]
        if len(vs) != 1:
            raise SystemExit(f"{e['slug']} {e.get('version') or e.get('version_id')}: expected exactly one matching version, found {len(vs)}")
        v = vs[0]
        f = [x for x in v["files"] if x["primary"]][0]
        deps = [d for d in v["dependencies"] if d["dependency_type"] == "required"]
        out.append({"path": ("mods/" if e["kind"] == "mod" else "resourcepacks/") + f["filename"],
                    "hashes": {"sha1": f["hashes"]["sha1"], "sha512": f["hashes"]["sha512"]},
                    "env": {"client": "required", "server": "unsupported"}, "downloads": [f["url"]], "fileSize": f["size"],
                    "_requires": [d["project_id"] for d in deps], "_plan": e["plan"]})
    json.dump(out, open(os.path.join(HERE, "third-party.json"), "w"), indent=2)
    print(f"resolved {len(out)} files; required dependencies named by Modrinth (check each is in the pack): "
          + ", ".join(sorted({d for o in out for d in o['_requires']})))


def main():
    if "--resolve" in sys.argv:
        return resolve()
    jar = sys.argv[1] if len(sys.argv) > 1 else None
    if jar is None:
        props = dict(l.strip().split("=", 1) for l in open(os.path.join(ROOT, "gradle.properties")) if "=" in l and not l.startswith("#"))
        jar = os.path.join(ROOT, "build", "libs", f"borderlink-{props['mod_version']}.jar")
    data = open(jar, "rb").read()
    name = os.path.basename(jar)
    index = {
        "formatVersion": 1, "game": "minecraft", "versionId": PACK_VERSION, "name": "BorderLink",
        "summary": "BorderLink on Forge 1.20.1 with MTR, tuned for local single-player (Apple Silicon friendly).",
        "files": [{k: v for k, v in f.items() if not k.startswith("_")} for f in json.load(open(os.path.join(HERE, "third-party.json")))],
        "dependencies": {"minecraft": "1.20.1", "forge": "47.4.28"},
    }
    out = os.path.join(HERE, f"BorderLink-{PACK_VERSION}.mrpack")
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        def add(path, content):
            i = zipfile.ZipInfo(path, (2026, 1, 1, 0, 0, 0)); i.compress_type = zipfile.ZIP_DEFLATED; i.external_attr = 0o644 << 16
            z.writestr(i, content)
        add("modrinth.index.json", json.dumps(index, indent=2) + "\n")
        add("overrides/mods/" + name, data)
        entries = json.load(open(os.path.join(HERE, "pack.json")))["entries"]
        files = json.load(open(os.path.join(HERE, "third-party.json")))  # same order as entries (see resolve)
        rp = [("file/" + os.path.basename(f["path"]), e.get("pack_format")) for e, f in zip(entries, files) if f["path"].startswith("resourcepacks/")]
        packs = [n for n, _ in rp]
        # Minecraft 1.20.1 (pack_format 15) drops any pack with another pack_format from `resourcePacks` at startup unless it is
        # also in `incompatibleResourcePacks`; but it drops a *compatible* pack that is listed there. So list only mismatches.
        # pack_format values are measured from each file's pack.mcmeta and recorded in pack.json.
        forced = [n for n, fmt in rp if fmt != 15]
        # applied only if the instance has no options.txt yet; enables the train resource packs (MTR reads them as ordinary resource packs)
        add("overrides/options.txt", "renderDistance:10\nmaxFps:120\nresourcePacks:" + json.dumps(["vanilla", "mod_resources"] + packs) + "\n"
            "incompatibleResourcePacks:" + json.dumps(forced) + "\n")
    print(out, hashlib.sha256(open(out, "rb").read()).hexdigest())


if __name__ == "__main__":
    main()
