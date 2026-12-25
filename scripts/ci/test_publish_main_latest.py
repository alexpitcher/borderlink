"""Publication order, tag movement and file identity, against a stand-in for gh (nothing is published)."""
import tempfile
import unittest
from pathlib import Path

import publish_main_latest as p

NEW, OLD = "b" * 40, "a" * 40


class FakeGitHub:
    def __init__(self, tag=None, status="ahead", main=NEW):
        self.tag, self.status, self.main = tag, status, main
        self.releases = {p.TAG: ["stale.mrpack"]} if tag else {}
        self.calls = []

    def __call__(self, *a):
        self.calls.append(a)
        if a[0] == "api" and a[1] == "-X":
            if a[2] == "DELETE":
                self.tag = None
            else:
                if self.tag:
                    return 1, "", "HTTP 422: Reference already exists"
                self.tag = a[-1].split("=")[1]
            return 0, "", ""
        if a[0] == "api":
            if "/compare/" in a[1]:
                return 0, self.status, ""
            if a[1].endswith("heads/main"):
                return 0, self.main, ""
            return (0, self.tag, "") if self.tag else (1, "", "HTTP 404: Not Found")
        verb, name = a[1], a[2]
        if verb == "create":
            self.releases[name] = [Path(f).name for f in a[a.index("--target") + 2:]]
        elif verb == "delete":
            if self.releases.pop(name, None) is None:
                return 1, "", "release not found"
            if "--cleanup-tag" in a:
                self.tag = None
        elif verb == "edit":
            self.releases[a[a.index("--tag") + 1]] = self.releases.pop(name)
        elif verb == "view":
            return 0, "\n".join(self.releases[name]), ""
        return 0, "", ""


class PublishTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.dist = Path(self.tmp.name)
        (self.dist / "modpack").mkdir()
        for name in ["BorderLink-1.mrpack", "extras.json", "install-extras.sh"]:
            (self.dist / "modpack" / name).write_text(name)
        (self.dist / "modpack" / "build-commit.txt").write_text(NEW + "\n")

    def tearDown(self):
        self.tmp.cleanup()

    def test_a_newer_build_replaces_the_files_and_moves_the_tag(self):
        gh = FakeGitHub(tag=OLD)
        self.assertTrue(p.publish(gh, "o/r", NEW, self.dist))
        self.assertEqual(gh.tag, NEW)
        self.assertEqual(sorted(gh.releases[p.TAG]), ["BorderLink-1.mrpack", "SHA256SUMS", "build-commit.txt", "extras.json", "install-extras.sh"])
        self.assertNotIn(p.STAGING, gh.releases)

    def test_first_publication_creates_tag_and_release(self):
        gh = FakeGitHub()
        self.assertTrue(p.publish(gh, "o/r", NEW, self.dist))
        self.assertEqual(gh.tag, NEW)

    def test_an_older_build_finishing_late_changes_nothing(self):
        gh = FakeGitHub(tag="c" * 40, status="behind")
        self.assertFalse(p.publish(gh, "o/r", NEW, self.dist))
        self.assertEqual(gh.tag, "c" * 40)
        self.assertEqual(gh.releases, {p.TAG: ["stale.mrpack"]})

    def test_a_rewritten_main_publishes_only_its_tip(self):
        self.assertTrue(p.publish(FakeGitHub(tag=OLD, status="diverged"), "o/r", NEW, self.dist))
        self.assertFalse(p.publish(FakeGitHub(tag=OLD, status="diverged", main="d" * 40), "o/r", NEW, self.dist))

    def test_an_artifact_of_another_commit_is_refused_before_anything_is_touched(self):
        (self.dist / "modpack" / "build-commit.txt").write_text(OLD)
        gh = FakeGitHub(tag=OLD)
        with self.assertRaises(p.Failed):
            p.publish(gh, "o/r", NEW, self.dist)
        self.assertEqual(gh.calls, [])


if __name__ == "__main__":
    unittest.main()
