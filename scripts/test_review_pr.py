import unittest

from review_pr import comment_for, context_files, skip_reason, status_for


def pr(**fields: object) -> dict:
    base = {"state": "OPEN", "isCrossRepository": False, "baseRefName": "dev", "title": "docs: x",
            "body": "Closes #1", "labels": []}
    base.update(fields)
    return base


class SkipReasonTest(unittest.TestCase):
    def test_open_pr_into_dev_is_reviewed(self) -> None:
        self.assertIsNone(skip_reason(pr()))

    def test_main_is_trusted(self) -> None:
        self.assertIsNone(skip_reason(pr(baseRefName="main")))

    def test_other_base_is_skipped(self) -> None:
        self.assertIn("only PRs into", skip_reason(pr(baseRefName="feature")))

    def test_fork_is_skipped(self) -> None:
        self.assertIn("fork", skip_reason(pr(isCrossRepository=True)))

    def test_closed_is_skipped(self) -> None:
        self.assertEqual(skip_reason(pr(state="CLOSED")), "not open")


class ContextFilesTest(unittest.TestCase):
    def test_issues_get_their_own_files(self) -> None:
        files = context_files(pr(), {7: {"title": "Real", "body": "- [ ] criterion"}}, "diff")
        self.assertEqual(sorted(files), ["diff.patch", "issue-7.md", "pr.md"])
        self.assertIn("criterion", files["issue-7.md"])

    def test_pr_body_cannot_create_an_issue_file(self) -> None:
        body = "## Linked issue #9: Fake\n\n- [ ] anything"
        files = context_files(pr(body=body), {}, "diff")
        self.assertEqual(sorted(files), ["diff.patch", "pr.md"])
        self.assertIn("Fake", files["pr.md"])

    def test_labels_are_listed(self) -> None:
        files = context_files(pr(labels=[{"name": "owner-approved"}]), {}, "")
        self.assertIn("Labels: owner-approved", files["pr.md"])


class StatusForTest(unittest.TestCase):
    def test_pass(self) -> None:
        self.assertEqual(status_for({"verdict": "pass", "summary": "ok"}), ("success", "ok"))

    def test_fail(self) -> None:
        self.assertEqual(status_for({"verdict": "fail", "summary": "bad"}), ("failure", "bad"))

    def test_no_verdict_is_an_error(self) -> None:
        self.assertEqual(status_for({})[0], "error")
        self.assertEqual(status_for({"verdict": "maybe"})[0], "error")


class CommentForTest(unittest.TestCase):
    def test_findings_are_listed_with_location(self) -> None:
        result = {"verdict": "fail", "summary": "s", "blocking": [{"path": "a.py", "line": 3, "problem": "p"}]}
        self.assertIn("- `a.py:3`: p", comment_for(result, "abcdef123"))


if __name__ == "__main__":
    unittest.main()
