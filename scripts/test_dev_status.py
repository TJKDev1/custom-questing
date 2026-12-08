import unittest

from dev_status import TITLE, alert_action, build_result, find_alert, issue_body, numbers, pr_state


def issue(number: int, title: str = TITLE, login: str = "app/github-actions") -> dict:
    return {"number": number, "title": title, "author": {"login": login}}


class FindAlertTest(unittest.TestCase):
    def test_issue_by_actions_with_the_title(self) -> None:
        self.assertEqual(find_alert([issue(7), issue(5, title="Other")]), 7)

    def test_same_title_by_anyone_else_is_ignored(self) -> None:
        self.assertIsNone(find_alert([issue(7, login="TJKDev1"), issue(8, login="app/dependabot")]))

    def test_oldest_of_several(self) -> None:
        self.assertEqual(find_alert([issue(9), issue(4, login="github-actions[bot]")]), 4)

    def test_none_open(self) -> None:
        self.assertIsNone(find_alert([]))


class PrStateTest(unittest.TestCase):
    def test_green_dev_passes(self) -> None:
        self.assertEqual(pr_state(None, [])[0], "success")

    def test_red_dev_fails_other_prs(self) -> None:
        self.assertEqual(pr_state(12, [3, 4])[0], "failure")

    def test_pr_linking_the_alert_passes(self) -> None:
        self.assertEqual(pr_state(12, [3, 12])[0], "success")

    def test_descriptions_fit_a_status(self) -> None:
        for alert, linked in ((None, []), (123456, []), (123456, [123456])):
            with self.subTest(alert=alert, linked=linked):
                self.assertLessEqual(len(pr_state(alert, linked)[1]), 140)


class BuildResultTest(unittest.TestCase):
    def test_all_jobs_passing_is_green(self) -> None:
        self.assertEqual(build_result(["success", "success"]), "success")

    def test_each_job_failing_alone_is_red(self) -> None:
        for results in (["failure", "success"], ["success", "failure"]):
            with self.subTest(results=results):
                self.assertEqual(build_result(results), "failure")

    def test_failure_wins_over_a_cancelled_job(self) -> None:
        self.assertEqual(build_result(["cancelled", "failure"]), "failure")

    def test_cancelled_or_skipped_job_without_a_failure_changes_nothing(self) -> None:
        for results in (["success", "cancelled"], ["skipped", "success"], []):
            with self.subTest(results=results):
                self.assertIsNone(alert_action(build_result(results), True, 12))


class AlertActionTest(unittest.TestCase):
    def test_failure_opens_an_issue(self) -> None:
        self.assertEqual(alert_action("failure", True, None), "open")

    def test_failure_with_an_open_issue_comments(self) -> None:
        self.assertEqual(alert_action("failure", True, 12), "comment")

    def test_success_closes_the_issue(self) -> None:
        self.assertEqual(alert_action("success", True, 12), "close")

    def test_success_without_an_issue_still_updates_the_prs(self) -> None:
        self.assertEqual(alert_action("success", True, None), "refresh")

    def test_build_of_an_older_commit_changes_nothing(self) -> None:
        for result in ("success", "failure"):
            with self.subTest(result=result):
                self.assertIsNone(alert_action(result, False, 12))

    def test_cancelled_or_skipped_build_changes_nothing(self) -> None:
        for result in ("cancelled", "skipped"):
            with self.subTest(result=result):
                self.assertIsNone(alert_action(result, True, None))


class NumbersTest(unittest.TestCase):
    def test_only_issues_in_this_repository(self) -> None:
        references = [{"number": 5, "repository": {"owner": {"login": "TJKDev1"}, "name": "custom-questing"}},
                      {"number": 6, "repository": {"owner": {"login": "other"}, "name": "custom-questing"}}]
        self.assertEqual(numbers("tjkdev1/Custom-Questing", references), [5])


class IssueBodyTest(unittest.TestCase):
    def test_links_the_run(self) -> None:
        body = issue_body("abc123", "https://github.com/o/r/actions/runs/1")
        self.assertIn("abc123", body)
        self.assertIn("https://github.com/o/r/actions/runs/1", body)


if __name__ == "__main__":
    unittest.main()
