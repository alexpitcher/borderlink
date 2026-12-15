#!/usr/bin/env python3
"""Validate and package BorderLink's optional resource packs as reproducible versioned ZIPs.

    python3 scripts/packs/build_zips.py           # validate, then write build/resourcepacks/<pack>-<version>.zip and SHA256SUMS
    python3 scripts/packs/build_zips.py --check   # validate and confirm two builds are byte-identical; writes nothing

Packages the committed folders under resourcepacks/ as they are; each pack's own generator remains its source.
Standard library only, so the modpack build can import it.
"""
import hashlib
import io
import json
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKS = ("borderlink-announcements", "borderlink-bta-fixes", "borderlink-fleet", "borderlink-gbr", "borderlink-menu", "borderlink-mtr-signs", "borderlink-pids", "borderlink-railway", "borderlink-sign-objects", "borderlink-station-ads", "borderlink-totems")
# Enabled by the modpack's first-run options.txt, and offered once to upgraded instances by client/pack/PackMigration.
ENABLED_BY_DEFAULT = PACKS
OUT = ROOT / "build" / "resourcepacks"
JUNK = (".DS_Store", "Thumbs.db", "desktop.ini")


def version():
    for line in (ROOT / "gradle.properties").read_text().splitlines():
        if line.startswith("mod_version="):
            return line.split("=", 1)[1].strip()
    raise SystemExit("mod_version missing from gradle.properties")


def zip_name(pack):
    return f"{pack}-{version()}.zip"


def files(pack):
    folder = ROOT / "resourcepacks" / pack
    return sorted(p.relative_to(folder).as_posix() for p in folder.rglob("*") if p.is_file())


def asset(pack, ref, kind, suffix=""):
    """resourcepacks/<pack>/assets/<ns>/<path> for a namespaced reference such as ns:textures/x.png."""
    ns, _, path = ref.partition(":")
    return ROOT / "resourcepacks" / pack / "assets" / ns / (path + suffix), f"{kind} {ref}"


def validate(pack):
    folder = ROOT / "resourcepacks" / pack
    errors, names = [], files(pack)
    if not names:
        return [f"{pack}: missing or empty"]
    for name in names:
        base = name.rsplit("/", 1)[-1]
        if base in JUNK or base.startswith("._") or base.endswith(".zip"):
            errors.append(f"{pack}: stray file {name}")
    parsed = {}
    for name in names:
        if name.endswith(".json") or name == "pack.mcmeta":
            try:
                parsed[name] = json.loads((folder / name).read_text(encoding="utf-8"))
            except (ValueError, UnicodeDecodeError) as e:
                errors.append(f"{pack}: {name} is not valid UTF-8 JSON ({e})")
    meta = parsed.get("pack.mcmeta", {}).get("pack", {})
    if meta.get("pack_format") != 15:
        errors.append(f"{pack}: pack.mcmeta pack_format must be 15 (Minecraft 1.20.1), is {meta.get('pack_format')!r}")
    if not meta.get("description"):
        errors.append(f"{pack}: pack.mcmeta has no description")

    refs = []
    mtr = parsed.get("assets/mtr/mtr_custom_resources.json", {})
    lang = parsed.get("assets/mtr/lang/en_us.json", {})
    for sign in mtr.get("signs", []):
        refs.append(asset(pack, sign["textureResource"], "sign texture"))
        pictogram_only = sign["customText"] == "" and sign["id"].endswith(("_square", "_compact"))   # deliberate text-free cells (docs/guides/sign-objects.md)
        if sign["customText"] not in lang and not pictogram_only:
            errors.append(f"{pack}: sign {sign['id']} has no en_us text {sign['customText']}")
    for obj in mtr.get("objects", []):
        refs.append(asset(pack, obj["modelResource"], "object model"))
        refs.append(asset(pack, obj["textureResource"], "object texture"))
        if obj["name"] not in lang:
            errors.append(f"{pack}: object {obj['id']} has no en_us name {obj['name']}")
    for veh in mtr.get("vehicles", []):
        if not veh.get("name") or not veh.get("description"):
            errors.append(f"{pack}: vehicle {veh.get('id')} must define both name and description")
        for m in veh.get("models", []):
            tref = m.get("textureResource", "")
            if "borderlink" in tref:   # MTR accepts the texture with or without its .png extension
                refs.append(asset(pack, tref, f"vehicle texture for {veh['id']}", "" if tref.endswith(".png") else ".png"))
    for vehicle in mtr.get("vehicles", []):   # OBJ vehicles: the model, its material library and every texture it names
        for model in vehicle["models"]:
            if model["modelResource"].startswith("mtr:"):   # a model in MTR's own jar (re-liveried stock), not this pack's
                continue
            obj, _ = asset(pack, model["modelResource"], "vehicle model")
            refs += [(obj, f"vehicle model {model['modelResource']}"), 
                     asset(pack, model["modelPropertiesResource"], "vehicle model properties"),
                     asset(pack, model["positionDefinitionsResource"], "vehicle position definitions")]
            if obj.is_file():
                for line in obj.read_text(encoding="utf-8").splitlines():
                    if line.startswith("mtllib "):
                        mtl = obj.parent / line.split(None, 1)[1]
                        refs.append((mtl, f"material library {line.split(None, 1)[1]} of {model['modelResource']}"))
                        if mtl.is_file():
                            refs += [(mtl.parent / m.split(None, 1)[1], f"texture {m.split(None, 1)[1]} of {model['modelResource']}")
                                     for m in mtl.read_text(encoding="utf-8").splitlines() if m.startswith("map_Kd ")]
    ids = [x["id"] for x in mtr.get("vehicles", []) + mtr.get("signs", []) + mtr.get("objects", [])]
    if len(ids) != len(set(ids)):
        errors.append(f"{pack}: duplicate MTR resource ids")
    for name, data in parsed.items():
        if name.endswith("joban_custom_resources.json"):
            for preset in data.get("pids_images", []):
                refs += [asset(pack, f, "PIDS script") for f in preset.get("scriptFiles", [])]
        if name.endswith("/sounds.json"):
            ns = name.split("/")[1]
            for event, spec in data.items():
                for sound in spec.get("sounds", []):
                    ref = sound if isinstance(sound, str) else sound["name"]
                    if ":" not in ref:
                        ref = f"{ns}:{ref}"
                    n, _, path = ref.partition(":")
                    refs.append(asset(pack, f"{n}:sounds/{path}", f"sound for {event}", ".ogg"))
    for path, what in dict.fromkeys(refs):
        if not path.is_file():
            errors.append(f"{pack}: missing {what}")
    return errors


def zip_bytes(pack):
    folder = ROOT / "resourcepacks" / pack
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for name in files(pack):
            info = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.create_system = 3
            info.external_attr = 0o644 << 16
            z.writestr(info, (folder / name).read_bytes())
    return buf.getvalue()


def validate_all():
    errors = [e for pack in PACKS for e in validate(pack)]
    if errors:
        raise SystemExit("resource pack check failed:\n  " + "\n  ".join(errors))


def main():
    validate_all()
    built = {pack: zip_bytes(pack) for pack in PACKS}
    if "--check" in sys.argv:
        for pack in PACKS:
            if zip_bytes(pack) != built[pack]:
                raise SystemExit(f"{pack}: two builds differ")
        for pack, data in built.items():
            print(f"{hashlib.sha256(data).hexdigest()}  {zip_name(pack)}  ({len(files(pack))} files)")
        print(f"resource packs ok: {len(PACKS)} validated, builds reproducible")
        return
    OUT.mkdir(parents=True, exist_ok=True)
    sums = []
    for pack, data in built.items():
        (OUT / zip_name(pack)).write_bytes(data)
        sums.append(f"{hashlib.sha256(data).hexdigest()}  {zip_name(pack)}")
    (OUT / "SHA256SUMS").write_text("\n".join(sums) + "\n")
    print("\n".join(sums))


if __name__ == "__main__":
    main()
