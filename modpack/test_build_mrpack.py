"""Offline tests for the companion-jar pin checks in build_mrpack.py (#251). Synthetic archives and a mocked download: no mod is fetched."""
import hashlib, io, os, sys, tempfile, unittest, zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build_mrpack as bm


def pin(file, data):
    return {"project": "Test", "file": file, "url": "https://example.invalid/" + file, "size": len(data), "sha256": hashlib.sha256(data).hexdigest()}


def opener_for(payloads):
    class Resp(io.BytesIO):
        def __enter__(self):
            return self

        def __exit__(self, *a):
            return False

    def opener(url, timeout=None):
        return Resp(payloads[url])
    return opener


def artifact(path, members):
    """members: [(zip path, bytes)], written in order (repeat a path to make a duplicate)."""
    with zipfile.ZipFile(path, "w") as z:
        for name, data in members:
            z.writestr(name, data)
    return path


class CompanionJarsTest(unittest.TestCase):
    def test_matching_download_is_returned(self):
        data = b"companion-bytes"
        pins = [pin("c.jar", data)]
        got = bm.companion_jars(pins, opener_for({pins[0]["url"]: data}))
        self.assertEqual(got, {"c.jar": data})

    def test_wrong_sha_is_refused(self):
        data = b"companion-bytes"
        pins = [pin("c.jar", data)]
        with self.assertRaises(SystemExit):
            bm.companion_jars(pins, opener_for({pins[0]["url"]: b"XXXXXXXXXXXXXXX"}))

    def test_wrong_size_is_refused(self):
        data = b"companion-bytes"
        pins = [pin("c.jar", data)]
        with self.assertRaises(SystemExit):
            bm.companion_jars(pins, opener_for({pins[0]["url"]: data + b"!"}))


class CompanionErrorsTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.mkdtemp()
        self.data = b"companion-bytes"
        self.pins = [pin("c.jar", self.data)]

    def path(self, name):
        return os.path.join(self.dir, name)

    def test_good_companion_passes(self):
        a = artifact(self.path("ok.mrpack"), [("overrides/mods/c.jar", self.data)])
        self.assertEqual(bm.companion_errors(a, self.pins), [])

    def test_missing_companion_is_reported(self):
        a = artifact(self.path("missing.mrpack"), [("overrides/mods/other.jar", b"x")])
        errs = bm.companion_errors(a, self.pins)
        self.assertEqual(len(errs), 1)
        self.assertIn("missing", errs[0])

    def test_duplicate_companion_is_reported(self):
        a = artifact(self.path("dup.mrpack"), [("overrides/mods/c.jar", self.data), ("overrides/mods/c.jar", self.data)])
        errs = bm.companion_errors(a, self.pins)
        self.assertEqual(len(errs), 1)
        self.assertIn("2 times", errs[0])

    def test_wrong_size_is_reported(self):
        a = artifact(self.path("size.mrpack"), [("overrides/mods/c.jar", self.data + b"!")])
        errs = bm.companion_errors(a, self.pins)
        self.assertEqual(len(errs), 1)
        self.assertIn("bytes", errs[0])

    def test_wrong_sha_with_same_size_is_reported(self):
        same_size = b"X" * len(self.data)
        a = artifact(self.path("sha.mrpack"), [("overrides/mods/c.jar", same_size)])
        errs = bm.companion_errors(a, self.pins)
        self.assertEqual(len(errs), 1)
        self.assertIn("SHA256", errs[0])


if __name__ == "__main__":
    unittest.main()
