#!/usr/bin/env python3
"""Judges one #255 atlas reproduction run from run/atlas_repro.json and run/logs/latest.log, and writes the verdict back into the JSON.

  reproduced            reload finished, a NullPointerException came out of the paletted sprite supplier, and every file pack was dropped
  not_reproduced        reload finished with neither. It does NOT show the player's crash is fixed: this is a dev client, not the Prism pack
  npe_without_reset     the matching exception, but the selection survived
  other_reload_failure  the selection was dropped for some other reason
  timeout / init_failure  the reload never finished / the client never got far enough to try

Exit 0 only for the first two, the outcomes that answer the question.
"""
import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RESET_LINE = "removing all selected resourcepacks"
FRAMES = ("PalettedPermutations", "PalettedSpriteSupplier")


def has_atlas_npe(log_text):
    """True only for a NullPointerException whose own stack frames include the paletted sprite supplier."""
    npe = False
    for line in log_text.splitlines():
        stripped = line.lstrip()
        if stripped.startswith("at "):
            if npe and any(f in stripped for f in FRAMES):
                return True
        elif not stripped.startswith("..."):
            # any other line ends the previous exception's frames: a new header, a "Caused by", or ordinary log output
            npe = "java.lang.NullPointerException" in line
    return False


def verdict(facts, log_text):
    if facts is None:
        return "init_failure"
    if facts.get("status") != "completed":
        return facts.get("status") or "init_failure"
    npe = has_atlas_npe(log_text)
    reset = RESET_LINE in log_text and not any(p.startswith("file/") for p in facts.get("selected_after", []))
    if npe:
        return "reproduced" if reset else "npe_without_reset"
    return "other_reload_failure" if reset else "not_reproduced"


def differences(facts, order, shipped_mods):
    """How this run differs from the shipped instance, as far as it can be known from the files."""
    before = facts.get("selected_before", [])
    return {
        "packs_wanted_but_not_selected": [p for p in order if p not in before],
        "selected_in_shipped_order": [p for p in before if p in order] == [p for p in order if p in before],
        "shipped_mod_jars": shipped_mods,
        "note": "Dev client: the mods loaded are those in 'mods', not the shipped jars; packs are selected in code, not through the screen; "
                "no shipped options.txt or mod config is applied.",
    }


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8")) if path.is_file() else None


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--root", default=str(ROOT))
    root = Path(ap.parse_args(argv).root)
    out = root / "run" / "atlas_repro.json"
    log = root / "run" / "logs" / "latest.log"
    facts = read_json(out)
    result = verdict(facts, log.read_text(encoding="utf-8", errors="replace") if log.is_file() else "")
    record = dict(facts or {}, verdict=result)
    if facts is not None:
        manifest = json.loads((ROOT / "modpack" / "third-party.json").read_text(encoding="utf-8"))
        mods = [f["path"].split("/", 1)[1] for f in manifest if f["path"].startswith("mods/")]
        record["differences"] = differences(facts, read_json(root / "run" / "atlas_pack_order.json") or [], mods)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(record, indent=2), encoding="utf-8")
    print(f"[atlas_verdict] {result}")
    return 0 if result in ("reproduced", "not_reproduced") else 1


if __name__ == "__main__":
    sys.exit(main())
