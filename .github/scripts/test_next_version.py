import unittest

from next_version import next_tag


class ReleaseVersionTest(unittest.TestCase):
    def test_initial_version(self):
        self.assertEqual(next_tag("patch", [], [], []), ("v0.0.1", False))

    def test_stable_tags_are_compared_numerically(self):
        tags = ["v0.9.9", "v0.10.12", "v1.0.0-beta.1", "v01.0.1", "nightly"]
        for bump, expected in [("patch", "v0.10.13"), ("minor", "v0.11.0"), ("major", "v1.0.0")]:
            with self.subTest(bump=bump):
                self.assertEqual(next_tag(bump, tags, [], tags), (expected, False))

    def test_published_commit_cannot_be_released_twice(self):
        with self.assertRaisesRegex(ValueError, "already has a release"):
            next_tag("minor", ["v0.1.0"], ["v0.1.0"], ["v0.1.0"])

    def test_draft_names_are_reserved_even_before_tag_creation(self):
        self.assertEqual(next_tag("patch", ["v0.1.0"], [], ["v0.1.1"]), ("v0.1.2", False))

    def test_tag_after_failed_dispatch_can_only_retry_the_same_bump(self):
        args = (["v0.1.0", "v0.1.1"], ["v0.1.1"], ["v0.1.0"])
        self.assertEqual(next_tag("patch", *args), ("v0.1.1", True))
        with self.assertRaisesRegex(ValueError, "already tagged"):
            next_tag("minor", *args)

    def test_unknown_bump_is_rejected(self):
        with self.assertRaises(ValueError):
            next_tag("nightly", ["v0.1.0"], [], [])
