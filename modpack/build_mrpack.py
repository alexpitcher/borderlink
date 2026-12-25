#!/usr/bin/env python3
"""Build the BorderLink Prism modpack (.mrpack, Modrinth format; Prism Launcher imports it directly).

    python3 modpack/build_mrpack.py --resolve   # (network) re-pin pack.json into third-party.json
    ./gradlew build                      # produces build/libs/borderlink-<version>.jar
    python3 modpack/build_mrpack.py      # writes modpack/BorderLink-<pack version>.mrpack
    python3 modpack/build_mrpack.py --check [file.mrpack]   # offline: validate each file's env (CI); optionally that .mrpack too
    python3 modpack/build_mrpack.py --refresh   # rebuild the committed .mrpack around the jar it already carries (after a pack change)

Third-party mods are NOT bundled: third-party.json lists exact files, URLs and SHA hashes, which the launcher downloads and
verifies. Only the BorderLink jar, the companion jars in companion-jars.json (downloaded and checked by size and SHA256), options.txt, config/mtr.json, config/oculus.properties and the shader settings file travel inside the pack. Standard library only; output is deterministic.

Each file carries the mrpack `env` ({"client", "server"}: required / optional / unsupported). A server installer that honours it
skips every file whose server value is "unsupported", so this must not be a blanket value. The client side is always "required"
(this is the client distribution). The server side comes from, in order: an explicit `"env"` in the pack.json entry; "unsupported"
for resource packs and shader packs (a dedicated server never loads them); otherwise the Modrinth project's `server_side`. Modrinth "unknown" fails
the resolve until pack.json says what it should be. pack.json's `server_required` lists the slugs that must be server-required;
`--check` fails if one is not.
"""
import hashlib, json, os, re, sys, urllib.request, zipfile

PACK_VERSION = "0.1.0-alpha1"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HERE = os.path.join(ROOT, "modpack")
ENV_VALUES = ("required", "optional", "unsupported")


def own_packs():
    """{zip name: bytes} for BorderLink's own optional resource packs, validated and built reproducibly (scripts/packs)."""
    sys.path.insert(0, os.path.join(ROOT, "scripts", "packs"))
    import build_zips
    build_zips.validate_all()
    return {build_zips.zip_name(p): build_zips.zip_bytes(p) for p in build_zips.PACKS}


def companion_pins():
    """The pinned companion mods (companion-jars.json): [{file, url, size, sha256, ...}]."""
    return json.load(open(os.path.join(HERE, "companion-jars.json")))


def companion_jars(pins=None, opener=urllib.request.urlopen):
    """{zip name: bytes} for companion mods that the pack bundles. Each download must match its pinned size and SHA256."""
    out = {}
    for c in (companion_pins() if pins is None else pins):
        with opener(c["url"], timeout=120) as r:
            data = r.read()
        if len(data) != c["size"] or hashlib.sha256(data).hexdigest() != c["sha256"]:
            raise SystemExit(f"{c['file']}: downloaded {len(data)} bytes, sha256 mismatch with companion-jars.json")
        out[c["file"]] = data
    return out


def companion_errors(artifact, pins):
    """Offline: each pinned companion must appear exactly once in the .mrpack's overrides/mods, with the pinned size and SHA256."""
    z = zipfile.ZipFile(artifact)
    names = z.namelist()
    errors = []
    for c in pins:
        path = "overrides/mods/" + c["file"]
        n = names.count(path)
        if n == 0:
            errors.append(f"{artifact}: companion {c['file']} is missing")
        elif n > 1:
            errors.append(f"{artifact}: companion {c['file']} is in the pack {n} times")
        else:
            data = z.read(path)
            if len(data) != c["size"] or hashlib.sha256(data).hexdigest() != c["sha256"]:
                errors.append(f"{artifact}: {path} has {len(data)} bytes or a SHA256 that differs from companion-jars.json (stale or replaced)")
    return errors




def default_on_packs():
    """Zip names of BorderLink's own packs that the first-run options.txt enables (the main-menu background)."""
    sys.path.insert(0, os.path.join(ROOT, "scripts", "packs"))
    import build_zips
    return [build_zips.zip_name(p) for p in build_zips.ENABLED_BY_DEFAULT]


def env_for(entry, project):
    """(env, source) for one pack.json entry. `project` is the Modrinth project JSON (None for resource packs and explicit env)."""
    if "env" in entry:
        env, source = dict(entry["env"]), "pack.json"
    elif entry["kind"] in ("resourcepack", "shaderpack"):
        env, source = {"client": "required", "server": "unsupported"}, entry["kind"]
    else:
        name = entry.get("slug") or entry.get("path")
        if project["client_side"] == "unsupported":
            raise SystemExit(f"{name}: Modrinth says client_side=unsupported, so it does not belong in a client pack; add an explicit \"env\" in pack.json if it does")
        if project["server_side"] not in ENV_VALUES:
            raise SystemExit(f"{name}: Modrinth server_side is {project['server_side']!r}; add an explicit \"env\" in pack.json (server: required/optional/unsupported)")
        env, source = {"client": "required", "server": project["server_side"]}, "modrinth"
    if set(env) != {"client", "server"} or any(v not in ENV_VALUES for v in env.values()):
        raise SystemExit(f"{entry.get('slug') or entry.get('path')}: invalid env {env!r}; need client and server, each one of {ENV_VALUES}")
    return env, source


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
            env, source = env_for(e, None)
            out.append({"path": f["path"], "hashes": {"sha1": f["hashes"]["sha1"], "sha512": f["hashes"]["sha512"]},
                        "env": env, "downloads": [f["downloads"][0]], "fileSize": f["fileSize"],
                        "_requires": [], "_plan": e["plan"], "_env_source": source})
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
        project = get(f"https://api.modrinth.com/v2/project/{e['slug']}") if e["kind"] == "mod" and "env" not in e else None
        env, source = env_for(e, project)
        out.append({"path": {"mod": "mods/", "resourcepack": "resourcepacks/", "shaderpack": "shaderpacks/", "bta-legacy": "borderlink/bta-legacy/"}[e["kind"]] + f["filename"],
                    "hashes": {"sha1": f["hashes"]["sha1"], "sha512": f["hashes"]["sha512"]},
                    "env": env, "downloads": [f["url"]], "fileSize": f["size"],
                    "_requires": [d["project_id"] for d in deps], "_plan": e["plan"], "_env_source": source})
    with open(os.path.join(HERE, "third-party.json"), "w", newline="\n") as fh:   # LF and a final newline on every OS, so a re-resolve is byte-stable
        json.dump(out, fh, indent=2)
        fh.write("\n")
    print(f"resolved {len(out)} files; required dependencies named by Modrinth (check each is in the pack): "
          + ", ".join(sorted({d for o in out for d in o['_requires']})))


def check(artifact=None):
    """Offline validation (CI). Every file has a valid env; resource packs are server-unsupported; every slug in pack.json's
    `server_required` is server-required; and, if given, a built .mrpack's index carries exactly third-party.json's files."""
    pack = json.load(open(os.path.join(HERE, "pack.json")))
    entries, files = pack["entries"], json.load(open(os.path.join(HERE, "third-party.json")))
    errors = []
    if len(entries) != len(files):
        errors.append(f"pack.json has {len(entries)} entries but third-party.json has {len(files)} files: re-run --resolve")
    must = set(pack.get("server_required", []))
    seen = set()
    for e, f in zip(entries, files):
        env, name = f.get("env"), f["path"]
        if not isinstance(env, dict) or set(env) != {"client", "server"} or any(v not in ENV_VALUES for v in env.values()):
            errors.append(f"{name}: invalid env {env!r}")
            continue
        if name.startswith(("resourcepacks/", "shaderpacks/")) and env["server"] != "unsupported":
            errors.append(f"{name}: a resource or shader pack must be server=unsupported, is {env['server']!r}")
        if e.get("slug") in must and e.get("kind") == "mod":
            seen.add(e["slug"])
            if env["server"] != "required":
                errors.append(f"{name} ({e['slug']}): listed in server_required but env.server is {env['server']!r}")
    for slug in sorted(must - seen):
        errors.append(f"server_required names {slug!r}, which is not a slug in pack.json entries")
    # The upgrade hook (OwnPackSelection.STEMS) must name exactly the packs this release ships, all at pack_format 15.
    sys.path.insert(0, os.path.join(ROOT, "scripts", "packs"))
    import build_zips
    java = open(os.path.join(ROOT, "src", "main", "java", "io", "github", "alexpitcher", "borderlink", "core", "pack", "OwnPackSelection.java"), encoding="utf-8").read()
    stems = re.findall(r'"(borderlink-[a-z-]+)"', java.split("STEMS = List.of(", 1)[1].split(");", 1)[0])
    if sorted(stems) != sorted(build_zips.PACKS):
        errors.append(f"OwnPackSelection.STEMS {sorted(stems)} differs from build_zips.PACKS {sorted(build_zips.PACKS)}")
    for p in build_zips.PACKS:
        fmt = json.load(open(os.path.join(ROOT, "resourcepacks", p, "pack.mcmeta")))["pack"]["pack_format"]
        if fmt != 15:
            errors.append(f"{p}: pack_format is {fmt}, Minecraft 1.20.1 needs 15")
    extras = json.load(open(os.path.join(HERE, "extras.json")))
    for x in extras:
        if x.get("server") not in ENV_VALUES:
            errors.append(f"extras.json {x['path']}: \"server\" must be one of {ENV_VALUES}, is {x.get('server')!r}")
        elif x["server"] == "unsupported" and not x.get("server_why"):
            errors.append(f"extras.json {x['path']}: server=unsupported needs a \"server_why\"")
    if artifact:
        index = json.loads(zipfile.ZipFile(artifact).read("modrinth.index.json"))
        if index["files"] != [{k: v for k, v in f.items() if not k.startswith("_")} for f in files]:
            errors.append(f"{artifact}: its modrinth.index.json files differ from third-party.json (stale artifact: rebuild it)")
        errors += companion_errors(artifact, companion_pins())
        z = zipfile.ZipFile(artifact)
        mtr = "client-overrides/config/mtr.json"
        if mtr not in z.namelist() or json.loads(z.read(mtr))["client"].get("disableShadowsForShaders") is not True:
            errors.append(f"{artifact}: {mtr} must set disableShadowsForShaders, or MTR signs go blank with shaders on")
        enabled = z.read("overrides/options.txt").decode()
        for name, data in own_packs().items():
            path = "client-overrides/resourcepacks/" + name
            if path not in z.namelist():
                errors.append(f"{artifact}: {path} is missing")
            elif z.read(path) != data:
                errors.append(f"{artifact}: {path} differs from the committed pack (stale artifact: rebuild it)")
            on = '"file/' + name + '"' in enabled
            if on != (name in default_on_packs()):
                errors.append(f"{artifact}: {name} must be {'enabled' if name in default_on_packs() else 'disabled'} by default")
    if errors:
        raise SystemExit("modpack check failed:\n  " + "\n  ".join(errors))
    sides = {s: sum(1 for f in files if f["env"]["server"] == s) for s in ENV_VALUES}
    print(f"modpack check ok: {len(files)} files, server side {sides}, {len(must)} server-required slugs verified" + (f"; {artifact} matches" if artifact else ""))


def main():
    if "--resolve" in sys.argv:
        return resolve()
    if "--check" in sys.argv:
        rest = [a for a in sys.argv[sys.argv.index("--check") + 1:] if not a.startswith("--")]
        return check(rest[0] if rest else None)
    jar = sys.argv[1] if len(sys.argv) > 1 and not sys.argv[1].startswith("--") else None
    if "--refresh" in sys.argv:
        # Rebuild the committed .mrpack around the BorderLink jar it already carries: refreshes the optional packs and the
        # manifest-derived files without needing a fresh jar build.
        z = zipfile.ZipFile(os.path.join(HERE, f"BorderLink-{PACK_VERSION}.mrpack"))
        name = next(n for n in z.namelist() if n.startswith("overrides/mods/borderlink"))
        jar = os.path.join(ROOT, "build", "mrpack-refresh", os.path.basename(name))
        os.makedirs(os.path.dirname(jar), exist_ok=True)
        open(jar, "wb").write(z.read(name))
    if jar is None:
        props = dict(l.strip().split("=", 1) for l in open(os.path.join(ROOT, "gradle.properties")) if "=" in l and not l.startswith("#"))
        jar = os.path.join(ROOT, "build", "libs", f"borderlink-{props['mod_version']}.jar")
    data = open(jar, "rb").read()
    name = os.path.basename(jar)
    index = {
        "formatVersion": 1, "game": "minecraft", "versionId": PACK_VERSION, "name": "BorderLink",
        "summary": "BorderLink on Forge 1.20.1 with MTR, tuned for local single-player. Shaders: Complementary Reimagined by EminGT.",
        "files": [{k: v for k, v in f.items() if not k.startswith("_")} for f in json.load(open(os.path.join(HERE, "third-party.json")))],
        "dependencies": {"minecraft": "1.20.1", "forge": "47.4.28"},
    }
    # Companions are downloaded and verified before anything is written, and the artifact is replaced only once it is complete:
    # a failed fetch or pin check leaves the previous good .mrpack in place.
    companions = companion_jars()
    out = os.path.join(HERE, f"BorderLink-{PACK_VERSION}.mrpack")
    tmp = out + ".tmp"
    with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as z:
        def add(path, content):
            i = zipfile.ZipInfo(path, (2026, 1, 1, 0, 0, 0)); i.compress_type = zipfile.ZIP_DEFLATED; i.external_attr = 0o644 << 16
            z.writestr(i, content)
        add("modrinth.index.json", json.dumps(index, indent=2) + "\n")
        add("overrides/mods/" + name, data)
        for companion, companion_data in companions.items():
            add("overrides/mods/" + companion, companion_data)
        # MTR's shadow pass blanks its own signs and arrival boards under Oculus shaders (docs/audit/shader-sign-visibility.md).
        # Parsed and re-serialised so the bytes don't depend on the checkout's line endings; client-overrides keeps it off servers.
        add("client-overrides/config/mtr.json", json.dumps(json.load(open(os.path.join(HERE, "config", "mtr.json"))), indent=2) + "\n")
        # Selects the bundled stock shader and turns it on (K toggles in game). Its licence asks for a credit when on by default.
        shader = next(os.path.basename(f["path"]) for f in index["files"] if f["path"].startswith("shaderpacks/"))
        add("client-overrides/config/oculus.properties", f"shaderPack={shader}\nenableShaders=true\n")
        # Bloom washes white signs out to blank glare; this is a settings file beside the unmodified pack, which the player can change in game.
        add(f"client-overrides/shaderpacks/{shader}.txt", "BLOOM_ENABLED=-1\n")
        entries = json.load(open(os.path.join(HERE, "pack.json")))["entries"]
        files = json.load(open(os.path.join(HERE, "third-party.json")))  # same order as entries (see resolve)
        rp = [("file/" + os.path.basename(f["path"]), e.get("pack_format")) for e, f in zip(entries, files) if f["path"].startswith("resourcepacks/")]
        packs = [n for n, _ in rp]
        # Minecraft 1.20.1 (pack_format 15) drops any pack with another pack_format from `resourcePacks` at startup unless it is
        # also in `incompatibleResourcePacks`; but it drops a *compatible* pack that is listed there. So list only mismatches.
        # pack_format values are measured from each file's pack.mcmeta and recorded in pack.json.
        forced = [n for n, fmt in rp if fmt != 15]
        # applied only if the instance has no options.txt yet; enables the train resource packs (MTR reads them as ordinary resource packs)
        add("overrides/options.txt", "renderDistance:10\nmaxFps:120\nresourcePacks:" + json.dumps(["vanilla", "mod_resources"] + packs + ["file/" + n for n in default_on_packs()]) + "\n"
            "incompatibleResourcePacks:" + json.dumps(forced) + "\n")
        # BorderLink's own packs travel inside the pack; all but the main-menu background are disabled until a player enables them.
        for name, data in own_packs().items():
            add("client-overrides/resourcepacks/" + name, data)
    os.replace(tmp, out)
    print(out, hashlib.sha256(open(out, "rb").read()).hexdigest())


if __name__ == "__main__":
    main()
