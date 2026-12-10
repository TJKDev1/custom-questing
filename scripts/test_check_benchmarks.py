import unittest

from check_benchmarks import (BASELINE, BUDGETS, NIGHTS, TITLE, breaches, find_alert, issue_body, measurements,
                              slowdowns, summary)

RELOAD = "io.github.tjkdev1.customquesting.pack.ReloadBenchmark.reloadChanged"


def result(benchmark: str, score: float, unit: str = "ms/op", params: dict[str, str] | None = None) -> dict:
    entry = {"benchmark": benchmark, "primaryMetric": {"score": score, "scoreUnit": unit}}
    if params is not None:
        entry["params"] = params
    return entry


class MeasurementsTest(unittest.TestCase):
    def test_times_are_in_milliseconds(self) -> None:
        results = [result("a.B.fast", 250.0, "ns/op"), result("a.B.mid", 3.0, "us/op"), result("a.B.slow", 2.0, "s/op")]
        self.assertEqual(measurements(results), {"a.B.fast": 0.00025, "a.B.mid": 0.003, "a.B.slow": 2000.0})

    def test_each_param_combination_is_its_own_entry(self) -> None:
        results = [result("a.B.run", 1.0, params={"size": "10"}), result("a.B.run", 2.0, params={"size": "100"})]
        self.assertEqual(measurements(results), {"a.B.run size=10": 1.0, "a.B.run size=100": 2.0})

    def test_unknown_unit_fails(self) -> None:
        with self.assertRaises(KeyError):
            measurements([result("a.B.run", 1.0, "ops/ms")])


class BreachesTest(unittest.TestCase):
    def test_reload_has_the_one_second_budget(self) -> None:
        self.assertEqual(BUDGETS[RELOAD], 1000.0)

    def test_over_budget_is_reported(self) -> None:
        found = breaches({RELOAD: 1200.0})
        self.assertEqual(len(found), 1)
        self.assertIn("ReloadBenchmark.reloadChanged: 1200 ms, budget 1000 ms", found[0])

    def test_under_budget_passes(self) -> None:
        self.assertEqual(breaches({RELOAD: 999.0}), [])

    def test_budgeted_benchmark_missing_from_the_results_is_reported(self) -> None:
        found = breaches({})
        self.assertEqual(len(found), 1)
        self.assertIn("wasn't measured", found[0])

    def test_benchmark_without_a_budget_never_breaches(self) -> None:
        self.assertEqual(breaches({RELOAD: 1.0, "a.B.run": 1e9}), [])


class SlowdownsTest(unittest.TestCase):
    @staticmethod
    def nights(*values: float) -> list[dict[str, float]]:
        return [{"a.B.run": value} for value in values]

    def test_three_slow_nights_are_reported(self) -> None:
        found = slowdowns(self.nights(100, 100, 100, 111, 112, 115))
        self.assertEqual(len(found), 1)
        self.assertIn("over the 3 before", found[0])

    def test_fewer_baseline_nights_than_slow_ones_reports_nothing(self) -> None:
        self.assertEqual(slowdowns(self.nights(100, 100, 120, 120, 120)), [])

    def test_slowdown_names_the_values(self) -> None:
        found = slowdowns(self.nights(100, 100, 100, 111, 112, 115))
        self.assertEqual(len(found), 1)
        self.assertIn("B.run: 111, 112, 115 ms", found[0])
        self.assertIn("median 100 ms", found[0])

    def test_two_slow_nights_are_not(self) -> None:
        self.assertEqual(slowdowns(self.nights(100, 100, 100, 100, 120, 120)), [])

    def test_ten_percent_exactly_is_not_a_slowdown(self) -> None:
        self.assertEqual(slowdowns(self.nights(100, 100, 100, 110, 110, 110)), [])

    def test_slower_by_less_than_ten_percent_is_not_a_slowdown(self) -> None:
        self.assertEqual(slowdowns(self.nights(100, 100, 100, 105, 109, 109.9)), [])

    def test_one_noisy_baseline_night_does_not_move_the_median(self) -> None:
        self.assertEqual(len(slowdowns(self.nights(100, 100, 500, 111, 111, 111))), 1)

    def test_baseline_stops_at_its_window(self) -> None:
        old = [200.0] * BASELINE + [100.0] * BASELINE
        self.assertEqual(len(slowdowns(self.nights(*old, 115, 115, 115))), 1)

    def test_too_few_nights_reports_nothing(self) -> None:
        self.assertEqual(slowdowns(self.nights(*[200.0] * NIGHTS)), [])
        self.assertEqual(slowdowns([]), [])

    def test_night_without_the_benchmark_is_skipped(self) -> None:
        nights = [*self.nights(100, 100, 100), {}, {"a.B.run": 120.0}, {"a.B.run": 120.0}, {"a.B.run": 120.0}]
        self.assertEqual(len(slowdowns(nights)), 1)

    def test_benchmark_gone_tonight_is_not_judged(self) -> None:
        self.assertEqual(slowdowns([*self.nights(100, 100, 100, 200, 200, 200), {}]), [])


class SummaryTest(unittest.TestCase):
    def test_lists_findings(self) -> None:
        self.assertIn("- slow\n", summary(["slow"]))

    def test_says_when_nothing_was_found(self) -> None:
        self.assertIn("No budget breached", summary([]))


class IssueTest(unittest.TestCase):
    def test_body_has_findings_and_run(self) -> None:
        body = issue_body(["B.run: 1200 ms, budget 1000 ms"], "https://example.com/run/1")
        self.assertIn("- B.run: 1200 ms, budget 1000 ms\n", body)
        self.assertIn("https://example.com/run/1", body)
        self.assertIn("## Acceptance criteria", body)

    def test_alert_is_the_actions_issue_with_the_title(self) -> None:
        issues = [{"number": 4, "title": TITLE, "author": {"login": "TJKDev1"}},
                  {"number": 9, "title": TITLE, "author": {"login": "app/github-actions"}},
                  {"number": 7, "title": "Other", "author": {"login": "app/github-actions"}}]
        self.assertEqual(find_alert(issues), 9)
        self.assertIsNone(find_alert([]))


if __name__ == "__main__":
    unittest.main()
