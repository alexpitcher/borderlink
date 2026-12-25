"""Tests for the client showcase planner and checker (#269). Run: python3 -m unittest discover -s scripts/ci -p 'test_*.py'"""
import json
import struct
import tempfile
import unittest
from pathlib import Path

import check_showcase as cs
import plan_showcases as ps

ROOT = Path(__file__).resolve().parents[2]

REGISTRY = {
    "alpha": {"property": "alpha", "source": "src/gametest/A.java", "done": "[AShowcase] done",
              "paths": ["build.gradle", "src/main/java/x/Alpha*.java", "src/main/java/x/core/**"]},
    "beta": {"property": "beta", "source": "src/gametest/B.java", "done": "[BShowcase] done",
             "paths": ["src/main/java/x/Beta.java"]},
    "slow": {"property": "slow", "source": "src/gametest/S.java", "done": "[SShowcase] done",
             "paths": ["src/main/java/x/Slow.java"], "diagnostic": True},
}

SOURCE_A = 'void run() { shot("a_one"); settle(9); shot("a_two"); shot("a_one"); }'


def png(width=4, height=3):
    """A structurally valid PNG: signature, IHDR, padding past the minimum size."""
    ihdr = struct.pack(">II", width, height) + bytes([8, 2, 0, 0, 0])
    return b"\x89PNG\r\n\x1a\n" + struct.pack(">I", 13) + b"IHDR" + ihdr + b"\0" * 4 + b"\0" * 2100


class GlobTests(unittest.TestCase):
    def test_star_stays_in_one_segment(self):
        self.assertTrue(ps.glob_to_regex("src/*.java").match("src/A.java"))
        self.assertFalse(ps.glob_to_regex("src/*.java").match("src/x/A.java"))

    def test_double_star_crosses_directories(self):
        rx = ps.glob_to_regex("src/main/java/x/core/**")
        self.assertTrue(rx.match("src/main/java/x/core/security/Alarm.java"))
        self.assertFalse(rx.match("src/main/java/x/Corey.java"))

    def test_star_inside_a_name(self):
        rx = ps.glob_to_regex("src/main/java/x/BlockSecurity*.java")
        self.assertTrue(rx.match("src/main/java/x/BlockSecurityLight.java"))
        self.assertFalse(rx.match("src/main/java/x/sub/BlockSecurityLight.java"))


class PlanTests(unittest.TestCase):
    def test_push_to_main_launches_no_client(self):
        self.assertEqual(ps.plan(REGISTRY, "push", ["src/main/java/x/Alpha1.java"]), [])

    def test_pull_request_runs_only_the_showcases_the_change_touches(self):
        self.assertEqual(ps.plan(REGISTRY, "pull_request", ["src/main/java/x/Beta.java"]), ["beta"])
        self.assertEqual(ps.plan(REGISTRY, "pull_request", ["src/main/java/x/core/security/A.java"]), ["alpha"])

    def test_docs_or_manifest_only_change_launches_nothing(self):
        self.assertEqual(ps.plan(REGISTRY, "pull_request", ["docs/guides/x.md", "modpack/pack.json"]), [])

    def test_build_file_change_touches_every_showcase_that_lists_it(self):
        self.assertEqual(ps.plan(REGISTRY, "pull_request", ["build.gradle"]), ["alpha"])

    def test_diagnostic_showcases_are_never_chosen_by_a_change(self):
        self.assertEqual(ps.plan(REGISTRY, "pull_request", ["src/main/java/x/Slow.java"]), [])

    def test_unreadable_change_runs_every_non_diagnostic_showcase(self):
        self.assertEqual(ps.plan(REGISTRY, "pull_request", None), ["alpha", "beta"])

    def test_dispatch_all_is_every_non_diagnostic_showcase(self):
        self.assertEqual(ps.plan(REGISTRY, "workflow_dispatch", [], "all"), ["alpha", "beta"])

    def test_dispatch_list_runs_exactly_those_including_diagnostic(self):
        self.assertEqual(ps.plan(REGISTRY, "workflow_dispatch", [], "slow, beta"), ["slow", "beta"])

    def test_dispatch_unknown_name_is_an_error(self):
        with self.assertRaises(SystemExit):
            ps.plan(REGISTRY, "workflow_dispatch", [], "nope")

    def test_dispatch_without_a_request_follows_the_change(self):
        self.assertEqual(ps.plan(REGISTRY, "workflow_dispatch", ["src/main/java/x/Beta.java"], ""), ["beta"])


class FixtureCase(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)
        (self.root / "src/gametest").mkdir(parents=True)
        (self.root / "src/gametest/A.java").write_text(SOURCE_A, encoding="utf-8")
        self.shots = self.root / "run/screenshots"
        self.shots.mkdir(parents=True)
        self.logs = self.root / "run/logs"
        self.logs.mkdir(parents=True)

    def tearDown(self):
        self._tmp.cleanup()

    def write_log(self, text):
        (self.logs / "latest.log").write_text(text, encoding="utf-8")

    def write_shot(self, name, data=None):
        (self.shots / f"{name}.png").write_bytes(data if data is not None else png())

    def verify(self, client_exit=0):
        ok, kind, details, produced, expected = cs.verify("alpha", REGISTRY, self.root, client_exit)
        return ok, kind, details


class VerifyTests(FixtureCase):
    def test_a_complete_run_passes(self):
        self.write_shot("a_one")
        self.write_shot("a_two")
        self.write_log("[x/INFO]: [AShowcase] a_one\n[AShowcase] done\n")
        self.assertEqual(self.verify()[:2], (True, "ok"))

    def test_a_missing_screenshot_fails_as_artifacts(self):
        self.write_shot("a_one")
        self.write_log("[AShowcase] done\n")
        ok, kind, details = self.verify()
        self.assertEqual((ok, kind), (False, "artifacts"))
        self.assertIn("a_two", details)

    def test_a_screenshot_that_is_not_a_png_is_missing(self):
        self.write_shot("a_one")
        self.write_shot("a_two", b"not a png" * 400)
        self.write_log("[AShowcase] done\n")
        self.assertEqual(self.verify()[:2], (False, "artifacts"))

    def test_an_empty_or_truncated_png_is_missing(self):
        self.write_shot("a_one", b"\x89PNG\r\n\x1a\n")
        self.write_shot("a_two")
        self.write_log("[AShowcase] done\n")
        self.assertEqual(self.verify()[:2], (False, "artifacts"))

    def test_the_client_timing_out_is_a_timeout(self):
        self.write_log("[AShowcase] started\n")
        self.assertEqual(self.verify(client_exit=124)[:2], (False, "timeout"))

    def test_the_showcases_own_wait_giving_up_is_a_behaviour_failure(self):
        self.write_log("[AShowcase] tick 2200\n[EVENTBUS] Exception caught: timed out waiting for: handover under way\n")
        self.assertEqual(self.verify(client_exit=1)[:2], (False, "behaviour"))

    def test_no_showcase_output_at_all_is_an_initialisation_failure(self):
        self.write_log("[minecraft/SpriteLoader] loading textures\n")
        ok, kind, details = self.verify(client_exit=1)
        self.assertEqual((ok, kind), (False, "initialisation"))

    def test_a_run_that_never_reaches_its_done_marker_is_incomplete(self):
        self.write_shot("a_one")
        self.write_shot("a_two")
        self.write_log("[AShowcase] a_one\n")
        self.assertEqual(self.verify()[:2], (False, "incomplete"))

    def test_a_failed_gradle_run_with_all_output_is_a_client_failure(self):
        self.write_shot("a_one")
        self.write_shot("a_two")
        self.write_log("[AShowcase] done\n")
        self.assertEqual(self.verify(client_exit=1)[:2], (False, "client"))

    def test_the_expected_names_come_from_the_source_without_repeats(self):
        self.assertEqual(cs.expected_shots(SOURCE_A), ["a_one", "a_two"])

    def test_a_showcase_without_shots_is_a_config_error(self):
        (self.root / "src/gametest/A.java").write_text("void run() {}", encoding="utf-8")
        self.assertEqual(self.verify()[:2], (False, "config"))


class RepositoryTests(unittest.TestCase):
    def test_the_real_registry_matches_build_gradle_and_the_sources(self):
        registry = cs.load_registry()
        self.assertEqual(cs.validate(registry, ROOT), [])

    def test_every_real_showcase_names_at_least_one_path(self):
        for name, entry in ps.load_registry().items():
            self.assertTrue(entry["paths"], name)

    def test_the_real_registry_is_valid_json(self):
        json.loads((ROOT / "scripts/ci/showcases.json").read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
