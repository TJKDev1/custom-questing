import unittest

from review_pr import (claude_command, comment_for, context_files, current_verdict, fingerprint, kind, prompt_for,
                       sharing_head, skip_reason, status_for, unchanged)


def pr(**fields: object) -> dict:
    base = {"state": "OPEN", "isCrossRepository": False, "baseRefName": "dev", "headRefName": "docs/1-x",
            "author": {"login": "TJKDev1"}, "title": "docs: x", "body": "Closes #1", "labels": []}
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


class KindTest(unittest.TestCase):
    def test_feature_pr_has_no_kind(self) -> None:
        self.assertIsNone(kind(pr()))

    def test_dependabot(self) -> None:
        self.assertEqual(kind(pr(author={"login": "app/dependabot"})), "dependabot")

    def test_release_and_sync(self) -> None:
        self.assertEqual(kind(pr(baseRefName="main", headRefName="dev")), "release")
        self.assertEqual(kind(pr(baseRefName="dev", headRefName="main")), "sync")

    def test_prompt_states_when_no_issue_is_needed(self) -> None:
        self.assertIn("needs no linked issue", prompt_for(1, pr(author={"login": "app/dependabot"}), "h", "c"))
        self.assertNotIn("needs no linked issue", prompt_for(1, pr(), "h", "c"))


class ClaudeCommandTest(unittest.TestCase):
    def test_reviewer_is_restricted(self) -> None:
        command = claude_command("p", "head", "context")
        self.assertEqual(command[command.index("--tools") + 1], "Read,Grep,Glob")
        for flag in ("--strict-mcp-config", "--disable-slash-commands", "--no-session-persistence"):
            self.assertIn(flag, command)
        self.assertNotIn("--allowedTools", command)
        self.assertNotIn("--dangerously-skip-permissions", command)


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

    def test_pass_with_findings_fails(self) -> None:
        result = {"verdict": "pass", "summary": "ok", "blocking": [{"path": "a", "problem": "b"}]}
        self.assertEqual(status_for(result)[0], "failure")

    def test_no_verdict_is_an_error(self) -> None:
        self.assertEqual(status_for({})[0], "error")
        self.assertEqual(status_for({"verdict": "maybe"})[0], "error")


class FingerprintTest(unittest.TestCase):
    def test_changes_with_base_title_body_and_issues(self) -> None:
        issues = {1: {"title": "t", "body": "b"}}
        original = fingerprint(5, pr(), issues)
        self.assertEqual(original, fingerprint(5, pr(), issues))
        for changed in (fingerprint(5, pr(baseRefName="main"), issues), fingerprint(5, pr(title="other"), issues),
                        fingerprint(5, pr(body="other"), issues), fingerprint(6, pr(), issues),
                        fingerprint(5, pr(), {1: {"title": "t", "body": "edited"}})):
            self.assertNotEqual(original, changed)


class UnchangedTest(unittest.TestCase):
    def test_same_head_and_fingerprint(self) -> None:
        self.assertTrue(unchanged(("sha", "fp"), ("sha", "fp")))

    def test_edit_or_push_during_review_discards(self) -> None:
        self.assertFalse(unchanged(("sha", "fp"), ("sha", "fp2")))
        self.assertFalse(unchanged(("sha", "fp"), ("sha2", "fp")))


class SharingHeadTest(unittest.TestCase):
    def test_other_open_pr_on_same_commit_is_found(self) -> None:
        prs = [{"number": 1, "headRefOid": "a"}, {"number": 2, "headRefOid": "a"}, {"number": 3, "headRefOid": "b"}]
        self.assertEqual(sharing_head(prs, 1, "a"), [2])

    def test_only_pr_on_its_commit(self) -> None:
        self.assertEqual(sharing_head([{"number": 1, "headRefOid": "a"}], 1, "a"), [])


class CurrentVerdictTest(unittest.TestCase):
    def test_matching_verdict_counts(self) -> None:
        self.assertTrue(current_verdict([{"context": "review", "state": "success", "description": "abc ok"}], "abc"))

    def test_other_fingerprint_does_not_count(self) -> None:
        self.assertFalse(current_verdict([{"context": "review", "state": "success", "description": "xyz ok"}], "abc"))

    def test_pending_or_reset_does_not_count(self) -> None:
        self.assertFalse(current_verdict([{"context": "review", "state": "pending", "description": "abc running"}], "abc"))

    def test_only_latest_status_counts(self) -> None:
        statuses = [{"context": "review", "state": "pending", "description": "PR changed"},
                    {"context": "review", "state": "success", "description": "abc ok"}]
        self.assertFalse(current_verdict(statuses, "abc"))


class CommentForTest(unittest.TestCase):
    def test_findings_are_listed_with_location(self) -> None:
        result = {"verdict": "fail", "summary": "s", "blocking": [{"path": "a.py", "line": 3, "problem": "p"}]}
        self.assertIn("- `a.py:3`: p", comment_for(result, "abcdef123"))


if __name__ == "__main__":
    unittest.main()
