#!/usr/bin/env python3
"""Verifies one client showcase run (#269): what it must have produced, not merely that some screenshot exists.

  check_showcase.py property NAME                 print the Gradle property that starts the showcase (-P<property>)
  check_showcase.py hook NAME prepare|report      run the entry's optional commands before the client starts, or after it ends
  check_showcase.py validate                      registry is consistent: each property exists in build.gradle, each source has shots
  check_showcase.py verify NAME [--client-exit N] [--root DIR] [--summary FILE]
                                                  pass only if the client exited 0, the log has the showcase's done marker, and every
                                                  screenshot named by the showcase's shot("...") calls is a real PNG in run/screenshots

A failure is labelled by what went wrong, so a reviewer knows where to look:
  timeout         the client was killed by the time limit (exit 124)
  behaviour       the showcase's own wait gave up ("timed out waiting for: ...")
  initialisation  the showcase never logged a line: the client did not reach the world (e.g. a stall at texture loading)
  incomplete      the showcase started but did not reach its done marker (crash or early exit)
  artifacts       the run finished but a named screenshot is missing or not a valid PNG
  client          the Gradle run failed for another reason (non-zero exit)
"""
import argparse
import json
import re
import shlex
import struct
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
REGISTRY = ROOT / "scripts" / "ci" / "showcases.json"
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
MIN_PNG_BYTES = 2048
TIMEOUT_EXIT = 124
SHOT_CALL = re.compile(r'shot\("([^"]+)"\)')
WAIT_GAVE_UP = re.compile(r"timed out waiting for: (.*)")


def load_registry(path=REGISTRY):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    return {name: entry for name, entry in data.items() if not name.startswith("_")}


def expected_shots(source_text):
    """The screenshot names a showcase captures, in source order, without repeats."""
    seen, names = set(), []
    for name in SHOT_CALL.findall(source_text):
        if name not in seen:
            seen.add(name)
            names.append(name)
    return names


def is_png(path):
    try:
        data = path.read_bytes()
    except OSError:
        return False
    if len(data) < MIN_PNG_BYTES or not data.startswith(PNG_SIGNATURE):
        return False
    # the IHDR chunk must follow the signature and give a non-empty image
    if data[12:16] != b"IHDR":
        return False
    width, height = struct.unpack(">II", data[16:24])
    return width > 0 and height > 0


def classify(log_text, has_lines):
    """Why a run whose screenshots or marker are missing did not finish, from the client log alone."""
    gave_up = WAIT_GAVE_UP.search(log_text)
    if gave_up:
        return "behaviour", f"the showcase's own wait gave up: {gave_up.group(1).strip()}"
    if not has_lines:
        return "initialisation", "the showcase never logged a line: the client did not reach the world"
    return "incomplete", "the showcase started but did not log its done marker"


def verify(name, registry, root, client_exit):
    """Returns (ok, kind, details, produced, expected). Pure given the files under `root`."""
    if name not in registry:
        return False, "config", f"unknown showcase '{name}'", [], []
    entry = registry[name]
    source = root / entry["source"]
    if not source.is_file():
        return False, "config", f"showcase source not found: {entry['source']}", [], []
    expected = expected_shots(source.read_text(encoding="utf-8"))
    if not expected:
        return False, "config", f"no shot(\"...\") calls found in {entry['source']}", [], []

    if client_exit == TIMEOUT_EXIT:
        return False, "timeout", "the client was stopped by the time limit", [], expected
    log_path = root / "run" / "logs" / "latest.log"
    log_text = log_path.read_text(encoding="utf-8", errors="replace") if log_path.is_file() else ""
    tag = entry["done"].split("]")[0] + "]"        # e.g. "[BoothShowcase]": every line the showcase logs carries it
    has_lines = tag in log_text
    done = entry["done"] in log_text

    shots_dir = root / "run" / "screenshots"
    produced = [s for s in expected if is_png(shots_dir / f"{s}.png")]
    missing = [s for s in expected if s not in produced]

    if client_exit not in (0, None):
        kind, details = classify(log_text, has_lines)
        if kind == "incomplete":
            return False, "client", f"the Gradle run exited {client_exit}", produced, expected
        return False, kind, details, produced, expected
    if not done:
        kind, details = classify(log_text, has_lines)
        return False, kind, details, produced, expected
    if missing:
        return False, "artifacts", f"{len(missing)} of {len(expected)} screenshots missing or not a valid PNG: {', '.join(missing)}", produced, expected
    return True, "ok", f"{len(expected)} screenshots and the done marker", produced, expected


def run_hook(entry, kind, root=ROOT):
    """Runs the entry's commands of this kind in order; the first failure's exit code is returned."""
    for command in entry.get(kind, []):
        argv = shlex.split(command)
        if argv[0] == "python3":
            argv[0] = sys.executable
        code = subprocess.run(argv, cwd=root).returncode
        if code:
            return code
    return 0


def validate(registry, root):
    problems = []
    gradle = (root / "build.gradle").read_text(encoding="utf-8")
    for name, entry in registry.items():
        if f"hasProperty('{entry['property']}')" not in gradle:
            problems.append(f"{name}: build.gradle does not start a run with -P{entry['property']}")
        source = root / entry["source"]
        if not source.is_file():
            problems.append(f"{name}: source missing: {entry['source']}")
        elif not expected_shots(source.read_text(encoding="utf-8")):
            problems.append(f"{name}: no shot(\"...\") calls in {entry['source']}")
        if not entry.get("done"):
            problems.append(f"{name}: no done marker")
        if not entry.get("paths"):
            problems.append(f"{name}: no paths (it would never run on a change)")
    return problems


def write_summary(path, name, ok, kind, details, produced, expected):
    lines = [f"### Client showcase `{name}`: {'passed' if ok else 'failed (' + kind + ')'}", "", details, ""]
    lines.append(f"Screenshots: {len(produced)} of {len(expected)} produced.")
    lines.append("")
    for shot in expected:
        lines.append(f"- {'✅' if shot in produced else '❌'} `{shot}.png`")
    Path(path).write_text("\n".join(lines) + "\n", encoding="utf-8")


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    p_prop = sub.add_parser("property")
    p_prop.add_argument("name")
    sub.add_parser("validate")
    p_hook = sub.add_parser("hook")
    p_hook.add_argument("name")
    p_hook.add_argument("kind", choices=["prepare", "report"])
    p_verify = sub.add_parser("verify")
    p_verify.add_argument("name")
    p_verify.add_argument("--client-exit", type=int, default=0)
    p_verify.add_argument("--root", default=str(ROOT))
    p_verify.add_argument("--summary", default="")
    args = ap.parse_args(argv)
    registry = load_registry()

    if args.cmd == "property":
        if args.name not in registry:
            print(f"unknown showcase '{args.name}'", file=sys.stderr)
            return 2
        print(registry[args.name]["property"])
        return 0
    if args.cmd == "hook":
        return run_hook(registry[args.name], args.kind)
    if args.cmd == "validate":
        problems = validate(registry, ROOT)
        for p in problems:
            print(f"::error::{p}")
        print("registry ok" if not problems else f"{len(problems)} problem(s)")
        return 1 if problems else 0

    root = Path(args.root)
    ok, kind, details, produced, expected = verify(args.name, registry, root, args.client_exit)
    print(f"[check_showcase] {args.name}: {'PASS' if ok else 'FAIL (' + kind + ')'}: {details}")
    if args.summary:
        write_summary(args.summary, args.name, ok, kind, details, produced, expected)
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
