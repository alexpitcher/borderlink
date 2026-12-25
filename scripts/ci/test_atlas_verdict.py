"""The #255 verdict must not call a run reproduced, or finished, on weak evidence."""
import unittest

import atlas_verdict as av

NPE_TRACE = """[21:55:07] [Render thread/INFO]: Caught error loading resourcepacks, removing all selected resourcepacks
java.util.concurrent.CompletionException: java.lang.NullPointerException
\tat java.util.concurrent.CompletableFuture.encodeThrowable(CompletableFuture.java:315)
Caused by: java.lang.NullPointerException
\tat org.lwjgl.system.Checks.check(Checks.java:188)
\tat net.minecraft.client.renderer.texture.atlas.sources.PalettedPermutations$PalettedSpriteSupplier.get(PalettedPermutations.java:118)
\t... 9 more
"""
DONE = {"status": "completed", "selected_after": ["vanilla", "mod_resources"]}
KEPT = {"status": "completed", "selected_after": ["vanilla", "file/a.zip"]}


class VerdictTests(unittest.TestCase):
    def test_matching_exception_and_reset_is_reproduced(self):
        self.assertEqual(av.verdict(DONE, NPE_TRACE), "reproduced")

    def test_a_mention_of_the_class_is_not_an_exception(self):
        log = "[INFO]: PalettedPermutations atlas source loaded\njava.lang.NullPointerException\n\tat some.Other.get(Other.java:1)\n[INFO]: PalettedSpriteSupplier\n"
        self.assertFalse(av.has_atlas_npe(log))
        self.assertEqual(av.verdict(KEPT, log), "not_reproduced")

    def test_partial_evidence_is_reported_as_partial(self):
        self.assertEqual(av.verdict(KEPT, NPE_TRACE), "npe_without_reset")
        self.assertEqual(av.verdict(DONE, "removing all selected resourcepacks"), "other_reload_failure")

    def test_an_unfinished_run_answers_nothing(self):
        self.assertEqual(av.verdict({"status": "timeout"}, NPE_TRACE), "timeout")
        self.assertEqual(av.verdict(None, ""), "init_failure")


if __name__ == "__main__":
    unittest.main()
