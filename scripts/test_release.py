import unittest

from release import draft, notes_for, version_of

CHANGELOG = """# Changelog

## 1.2.0

### Fixes

- common: reject fractions

## 1.1.0

- old
"""


class DraftTest(unittest.TestCase):
    def test_groups_by_type_and_keeps_the_scope(self) -> None:
        text = draft("v1.1.0", ["fix(common): b", "feat: a", "perf(neoforge)!: c"])
        self.assertIn("### Features\n\n- a\n", text)
        self.assertIn("### Fixes\n\n- common: b\n", text)
        self.assertIn("### Performance\n\n- neoforge: c\n", text)
        self.assertLess(text.index("### Features"), text.index("### Fixes"))

    def test_leaves_out_other_types_and_empty_sections(self) -> None:
        text = draft("v1.1.0", ["docs: a", "ci(build): b", "not conventional", "fix: c"])
        self.assertNotIn("### Features", text)
        self.assertNotIn("- a", text)
        self.assertNotIn("- build: b", text)
        self.assertNotIn("not conventional", text)

    def test_names_the_last_tag(self) -> None:
        self.assertTrue(draft("v1.1.0", []).startswith("Commits since v1.1.0."))
        self.assertTrue(draft(None, []).startswith("Commits since the first commit."))


class VersionTest(unittest.TestCase):
    def test_accepts_major_minor_patch(self) -> None:
        self.assertEqual(version_of("v1.2.0"), "1.2.0")

    def test_rejects_other_tags(self) -> None:
        for tag in ("1.2.0", "v1.2", "v1.2.0-dev.3", "v1.2.0+1.21.1-neoforge", "release"):
            self.assertIsNone(version_of(tag), tag)


class NotesTest(unittest.TestCase):
    def test_returns_only_the_section_of_the_version(self) -> None:
        self.assertEqual(notes_for(CHANGELOG, "1.2.0"), "### Fixes\n\n- common: reject fractions")

    def test_last_section_runs_to_the_end(self) -> None:
        self.assertEqual(notes_for(CHANGELOG, "1.1.0"), "- old")

    def test_missing_version_is_empty(self) -> None:
        self.assertEqual(notes_for(CHANGELOG, "1.3.0"), "")
        self.assertEqual(notes_for(CHANGELOG, "1.2"), "")


if __name__ == "__main__":
    unittest.main()
