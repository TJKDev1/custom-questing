import pathlib
import subprocess
import tempfile
import unittest

import count_suppressions
from count_suppressions import count, counts_at, decide, is_approved, merged_tree


class JavaTest(unittest.TestCase):
    def test_each_name_in_suppress_warnings_counts(self) -> None:
        cases = {
            '@SuppressWarnings("NullAway")': 1,
            '@SuppressWarnings({"unchecked", "checkstyle:TodoComment"})': 2,
            '@SuppressWarnings(value = {"a", "b", "c"})': 3,
            '@java.lang.SuppressWarnings("rawtypes")': 1,
            "@SuppressWarnings(NAMES)": 1,
            '@SuppressWarnings ( "a" )': 1,
            "@SuppressWarnings({A, B, C})": 3,
            '@SuppressWarnings({"x)", "NullAway", "unchecked"})': 3,
            '@SuppressWarnings(/*)*/ {"NullAway","unchecked"})': 2,
            '@java. lang .SuppressWarnings("rawtypes")': 1,
        }
        for source, expected in cases.items():
            with self.subTest(source=source):
                self.assertEqual(count("A.java", source), expected)

    def test_other_markers_count(self) -> None:
        for source in ("// CHECKSTYLE:OFF", "// CHECKSTYLE.OFF: TodoComment", "// CHECKSTYLE.SUPPRESS: Name",
                       "// checkstyle:off", "// spotless:off", "// vale off", "/* vale CQ = NO */",
                       "// vale CQ.Puffery = NO", "@NullUnmarked", "@org.jspecify.annotations.NullUnmarked"):
            with self.subTest(source=source):
                self.assertEqual(count("src/A.java", source), 1)

    def test_other_code_does_not_count(self) -> None:
        source = '// CHECKSTYLE:ON\n// spotless:on\n// vale on\n// vale CQ = YES\nString valeOff = "x";\n@NullMarked\n'
        self.assertEqual(count("A.java", source), 0)


class ScriptTest(unittest.TestCase):
    def test_markers_count(self) -> None:
        for source in ("// biome-ignore lint/style/noNonNullAssertion: reason", "// biome-ignore-all lint: reason",
                       "// @ts-ignore", "// @ts-expect-error reason", "// @ts-nocheck", "// vale off"):
            for path in ("editor/src/a.ts", "editor/src/b.tsx", "editor/c.mjs"):
                with self.subTest(source=source, path=path):
                    self.assertEqual(count(path, source), 1)

    def test_other_code_does_not_count(self) -> None:
        self.assertEqual(count("a.ts", "// @ts-check\nconst biome = 1;\n"), 0)


class MarkdownTest(unittest.TestCase):
    def test_every_directive_that_turns_rules_off_counts(self) -> None:
        for source in ("<!-- vale off -->", "<!-- vale CQ = NO -->", "<!-- vale CQ.Puffery = NO -->",
                       "<!--vale CQ=NO-->", "<!-- Vale OFF -->", "<!-- vale Vale.Spelling = no -->",
                       "<!-- vale my-style.Rule = NO -->", '<!-- vale CQ.Puffery["seamless", "robust"] = NO -->',
                       '<!-- vale CQ.Puffery["a=b"] = NO -->', '<!-- vale CQ.Puffery["a>b"] = NO -->'):
            with self.subTest(source=source):
                self.assertEqual(count("docs/A.md", source), 1)

    def test_directives_that_turn_rules_on_and_prose_do_not_count(self) -> None:
        source = "<!-- vale on -->\n<!-- vale CQ = YES -->\nRejects `vale off` outside this file.\n"
        self.assertEqual(count("README.md", source + '@SuppressWarnings("x")\n'), 0)

    def test_other_files_do_not_count(self) -> None:
        self.assertEqual(count("scripts/check_docs.py", '"<!-- vale off -->"'), 0)


class GitTest(unittest.TestCase):
    def setUp(self) -> None:
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = pathlib.Path(tmp.name)
        self.addCleanup(setattr, count_suppressions, "git", count_suppressions.git)
        count_suppressions.git = self.git
        self.git("init", "-q", "-b", "dev")

    def git(self, *args: str, data: bytes | None = None) -> bytes:
        return subprocess.run(("git", "-c", "user.name=t", "-c", "user.email=t@t", *args), input=data,
                              cwd=self.root, check=True, capture_output=True).stdout

    def commit(self, files: dict[str, str]) -> str:
        for name, text in files.items():
            (self.root / name).parent.mkdir(parents=True, exist_ok=True)
            (self.root / name).write_text(text, encoding="utf-8")
        self.git("add", ".")
        self.git("commit", "-q", "-m", "x")
        return self.git("rev-parse", "HEAD").decode().strip()

    def test_reads_files_at_a_commit(self) -> None:
        self.commit({"docs/a b.md": "<!-- vale off -->\nü\n<!-- vale CQ = NO -->\n",
                     "A.java": '@SuppressWarnings({"a", "b"})\n', "notes.txt": "<!-- vale off -->\n"})
        self.assertEqual(counts_at("HEAD"), {"docs/a b.md": 2, "A.java": 2})

    def test_repeating_a_removal_from_the_base_branch_does_not_hide_a_new_suppression(self) -> None:
        self.commit({"A.java": '@SuppressWarnings("a")\nclass A {}\n', "B.java": "class B {}\n"})
        self.git("branch", "pr")
        base = self.commit({"A.java": "class A {}\n"})
        self.git("checkout", "-q", "pr")
        head = self.commit({"A.java": "class A {}\n", "B.java": '@SuppressWarnings("b")\nclass B {}\n'})
        tree = merged_tree(base, head)
        self.assertIsNotNone(tree)
        code, message = decide(counts_at(base), counts_at(str(tree)), approved=False)
        self.assertEqual(code, 1)
        self.assertIn("B.java: 0 -> 1", message)

    def test_conflicting_pr_has_no_merge_result(self) -> None:
        self.commit({"A.java": "class A {}\n"})
        self.git("branch", "pr")
        base = self.commit({"A.java": "class A { int y; }\n"})
        self.git("checkout", "-q", "pr")
        head = self.commit({"A.java": "class A { int x; }\n"})
        self.assertIsNone(merged_tree(base, head))


class DecideTest(unittest.TestCase):
    def test_same_or_lower_count_passes(self) -> None:
        self.assertEqual(decide({"a.md": 2}, {"a.md": 1, "b.md": 1}, approved=False)[0], 0)

    def test_raised_count_fails_and_names_the_file(self) -> None:
        code, message = decide({"a.md": 1}, {"a.md": 1, "B.java": 1}, approved=False)
        self.assertEqual(code, 1)
        self.assertIn("B.java: 0 -> 1", message)

    def test_raised_count_with_approval_passes(self) -> None:
        self.assertEqual(decide({}, {"B.java": 1}, approved=True)[0], 0)


class IsApprovedTest(unittest.TestCase):
    def test_status_and_label_approve(self) -> None:
        self.assertTrue(is_approved("success", ["allow-suppression"]))

    def test_owner_approved_alone_does_not(self) -> None:
        self.assertFalse(is_approved("success", ["owner-approved"]))

    def test_failed_or_missing_status_does_not_approve(self) -> None:
        for state in ("failure", "pending", "none", ""):
            with self.subTest(state=state):
                self.assertFalse(is_approved(state, ["allow-suppression"]))


if __name__ == "__main__":
    unittest.main()
