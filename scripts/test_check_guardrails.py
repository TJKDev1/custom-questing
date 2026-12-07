import pathlib
import unittest

from check_guardrails import UnsupportedPattern, decide, guarded_paths, is_approved, patterns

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
*.gradle.kts            @owner
"""

REPOSITORY_CODEOWNERS = pathlib.Path(__file__).resolve().parent.parent / ".github" / "CODEOWNERS"


class PatternsTest(unittest.TestCase):
    def test_supported_forms_load(self) -> None:
        self.assertEqual(len(patterns(CODEOWNERS)), 9)

    def test_unsupported_forms_fail_closed(self) -> None:
        for pattern in ("*.gradle/", "*.", "*.a/b", "**/*.kts", "docs/", "/config/*/x.yml", "README.md", "/", "**/",
                        "/a/[bc]"):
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

    def test_bare_directory_name_is_matched(self) -> None:
        changed = [".claude", "sub/.claude", ".github", "format/fixtures"]
        self.assertEqual(guarded_paths(self.rules, changed), sorted(changed))

    def test_extension_anywhere(self) -> None:
        changed = ["build.gradle.kts", "buildSrc/src/main/kotlin/checks.gradle.kts", "x.GRADLE.KTS/notes.txt"]
        self.assertEqual(guarded_paths(self.rules, changed), sorted(changed))

    def test_unguarded_file(self) -> None:
        changed = ["docs/DESIGN.md", "format/schema/quest.json", "build.gradle.kts.md", "docs/gradle.kts"]
        self.assertEqual(guarded_paths(self.rules, changed), [])


class RepositoryCodeownersTest(unittest.TestCase):
    def test_gradle_files_need_approval(self) -> None:
        rules = patterns(REPOSITORY_CODEOWNERS.read_text(encoding="utf-8"))
        for path in ("build.gradle.kts", "settings.gradle.kts", "common/build.gradle.kts", "build.gradle",
                     "settings.gradle", "common/build.gradle", "settings.gradle.dcl",
                     "common-exp/build.gradle.kts", "neoforge/build.gradle.kts", "fabric/build.gradle.kts",
                     "buildSrc/src/main/kotlin/checks.gradle.kts", "gradle/libs.versions.toml",
                     "gradle/wrapper/gradle-wrapper.properties", "gradle/wrapper/gradle-wrapper.jar",
                     "gradle.properties", "gradlew", "gradlew.bat"):
            with self.subTest(path=path):
                self.assertEqual(decide(guarded_paths(rules, [path]), approved=False)[0], 1)


class IsApprovedTest(unittest.TestCase):
    def test_status_and_label_approve(self) -> None:
        self.assertTrue(is_approved("success", ["owner-approved"]))

    def test_removed_label_revokes(self) -> None:
        self.assertFalse(is_approved("success", ["type: chore"]))

    def test_failed_or_missing_status_does_not_approve(self) -> None:
        for state in ("failure", "pending", "none", ""):
            with self.subTest(state=state):
                self.assertFalse(is_approved(state, ["owner-approved"]))


class DecideTest(unittest.TestCase):
    def test_nothing_guarded_passes(self) -> None:
        self.assertEqual(decide([], approved=False)[0], 0)

    def test_guarded_without_approval_fails(self) -> None:
        self.assertEqual(decide(["CLAUDE.md"], approved=False)[0], 1)

    def test_guarded_with_approval_passes(self) -> None:
        self.assertEqual(decide(["CLAUDE.md"], approved=True)[0], 0)


if __name__ == "__main__":
    unittest.main()
