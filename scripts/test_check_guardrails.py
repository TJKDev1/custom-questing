import unittest

from check_guardrails import UnsupportedPattern, decide, guarded_paths, patterns

CODEOWNERS = """
# comment
/.vale/                 @owner
/.github/               @owner
/CLAUDE.md              @owner
**/CLAUDE.md            @owner
**/CLAUDE.local.md      @owner
**/.claude/             @owner
/format/fixtures/       @owner
**/archunit/            @owner
"""


class PatternsTest(unittest.TestCase):
    def test_supported_forms_load(self) -> None:
        self.assertEqual(len(patterns(CODEOWNERS)), 8)

    def test_unsupported_forms_fail_closed(self) -> None:
        for pattern in ("*.gradle", "docs/", "/config/*/x.yml", "README.md", "/", "**/", "/a/[bc]"):
            with self.subTest(pattern=pattern), self.assertRaises(UnsupportedPattern):
                patterns(f"{pattern} @owner")


class GuardedPathsTest(unittest.TestCase):
    def setUp(self) -> None:
        self.rules = patterns(CODEOWNERS)

    def test_anchored_directory(self) -> None:
        self.assertEqual(guarded_paths(self.rules, [".github/workflows/docs.yml"]), [".github/workflows/docs.yml"])

    def test_nested_claude_files(self) -> None:
        changed = ["sub/CLAUDE.md", "deep/x/.claude/settings.json", "CLAUDE.md", "sub/CLAUDE.local.md"]
        self.assertEqual(guarded_paths(self.rules, changed), sorted(changed))

    def test_directory_anywhere(self) -> None:
        self.assertEqual(guarded_paths(self.rules, ["common/src/test/archunit/Rules.java"]),
                         ["common/src/test/archunit/Rules.java"])

    def test_case_is_ignored(self) -> None:
        changed = ["claude.md", "sub/.Claude/settings.json", ".GITHUB/workflows/x.yml"]
        self.assertEqual(guarded_paths(self.rules, changed), sorted(changed))

    def test_non_ascii_name_is_matched(self) -> None:
        self.assertEqual(guarded_paths(self.rules, [".github/workflows/é.yml"]), [".github/workflows/é.yml"])

    def test_unguarded_file(self) -> None:
        self.assertEqual(guarded_paths(self.rules, ["docs/DESIGN.md", "format/schema/quest.json"]), [])


class DecideTest(unittest.TestCase):
    def test_nothing_guarded_passes(self) -> None:
        self.assertEqual(decide([], approved=False)[0], 0)

    def test_guarded_without_approval_fails(self) -> None:
        self.assertEqual(decide(["CLAUDE.md"], approved=False)[0], 1)

    def test_guarded_with_approval_passes(self) -> None:
        self.assertEqual(decide(["CLAUDE.md"], approved=True)[0], 0)


if __name__ == "__main__":
    unittest.main()
