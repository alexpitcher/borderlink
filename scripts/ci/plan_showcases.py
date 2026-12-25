#!/usr/bin/env python3
"""Decides which client showcases a CI run launches (#269).

Prints a JSON array of showcase names from scripts/ci/showcases.json:

* push (main):          []. Tested main builds publish their artifacts; no Minecraft client is launched.
* pull_request:         the showcases whose paths the change touches. A typo, a docs or manifest-only change launches none.
                        If the diff cannot be read, every non-diagnostic showcase runs (fail safe, never silently skipped).
* workflow_dispatch:    --requested "all" runs every non-diagnostic showcase; a comma list runs exactly those (diagnostic ones
                        included, by name); an empty value falls back to the pull_request rule.

usage: plan_showcases.py --event EVENT [--base SHA --head SHA] [--requested LIST]
"""
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
REGISTRY = ROOT / "scripts" / "ci" / "showcases.json"


def load_registry(path=REGISTRY):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    return {name: entry for name, entry in data.items() if not name.startswith("_")}


def glob_to_regex(pattern):
    """'**' crosses directories, '*' and '?' stay within one path segment."""
    out, i = "", 0
    while i < len(pattern):
        if pattern.startswith("**/", i):
            out += "(?:.*/)?"
            i += 3
            continue
        if pattern.startswith("**", i):
            out += ".*"
            i += 2
            continue
        c = pattern[i]
        out += "[^/]*" if c == "*" else "[^/]" if c == "?" else re.escape(c)
        i += 1
    return re.compile("^" + out + "$")


def touches(paths, patterns):
    compiled = [glob_to_regex(p) for p in patterns]
    return any(rx.match(path) for path in paths for rx in compiled)


def changed_files(base, head):
    result = subprocess.run(["git", "diff", "--name-only", f"{base}...{head}"], cwd=ROOT, capture_output=True, text=True)
    if result.returncode != 0:
        raise RuntimeError(result.stderr.strip() or "git diff failed")
    return [line.strip().replace("\\", "/") for line in result.stdout.splitlines() if line.strip()]


def plan(registry, event, changed=None, requested=""):
    """The showcase names to run. `changed` is None when the diff could not be read (then everything runs)."""
    if event == "push":
        return []
    default = sorted(n for n, e in registry.items() if not e.get("diagnostic"))
    requested = (requested or "").strip()
    if event == "workflow_dispatch" and requested:
        if requested == "all":
            return default
        names = [n.strip() for n in requested.split(",") if n.strip()]
        unknown = [n for n in names if n not in registry]
        if unknown:
            raise SystemExit(f"unknown showcase(s): {', '.join(unknown)}; known: {', '.join(sorted(registry))}")
        return names
    if changed is None:
        return default
    return [n for n in default if touches(changed, registry[n]["paths"])]


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--event", required=True)
    ap.add_argument("--base", default="")
    ap.add_argument("--head", default="")
    ap.add_argument("--requested", default="")
    args = ap.parse_args(argv)
    registry = load_registry()
    changed = None
    if args.event == "pull_request" and args.base and args.head:
        try:
            changed = changed_files(args.base, args.head)
        except (RuntimeError, OSError) as err:
            print(f"plan_showcases: could not read the change ({err}); running every showcase", file=sys.stderr)
    names = plan(registry, args.event, changed, args.requested)
    print(json.dumps(names, separators=(",", ":")))
    return 0


if __name__ == "__main__":
    sys.exit(main())
