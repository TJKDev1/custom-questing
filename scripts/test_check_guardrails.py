import unittest

from check_guardrails import guarded_paths, patterns

CODEOWNERS = """
/.vale/                 @owner
/.github/               @owner
/CLAUDE.md              @owner
**/CLAUDE.md            @owner
**/CLAUDE.local.md      @owner
**/.claude/             @owner
/format/fixtures/       @owner
**/archunit/            @owner
"""


class GuardedPathsTest(unittest.TestCase):
    def setUp(self) -> None:
        self.rules = patterns(CODEOWNERS)

    def test_anchored_directory(self) -> None:
        self.assertEqual(guarded_paths(self.rules, [".github/workflows/docs.yml"]), [".github/workflows/docs.yml"])

    def test_nested_claude_files(self) -> None:
        changed = ["sub/CLAUDE.md", "deep/x/.claude/settings.json", "CLAUDE.md"]
        self.assertEqual(guarded_paths(self.rules, changed), sorted(changed))

    def test_directory_anywhere(self) -> None:
        self.assertEqual(guarded_paths(self.rules, ["common/src/test/archunit/Rules.java"]),
                         ["common/src/test/archunit/Rules.java"])

    def test_non_ascii_name_is_matched(self) -> None:
        self.assertEqual(guarded_paths(self.rules, [".github/workflows/é.yml"]), [".github/workflows/é.yml"])

    def test_case_is_ignored(self) -> None:
        changed = ["claude.md", "sub/.Claude/settings.json", ".GITHUB/workflows/x.yml"]
        self.assertEqual(guarded_paths(self.rules, changed), sorted(changed))

    def test_local_claude_file(self) -> None:
        self.assertEqual(guarded_paths(self.rules, ["sub/CLAUDE.local.md"]), ["sub/CLAUDE.local.md"])

    def test_unguarded_file(self) -> None:
        self.assertEqual(guarded_paths(self.rules, ["docs/DESIGN.md", "format/schema/quest.json"]), [])


if __name__ == "__main__":
    unittest.main()
