import unittest

from check_allocations import TOLERANCE, compare, measurements


def result(benchmark: str, bytes_per_op: float, params: dict[str, str] | None = None) -> dict:
    entry = {"benchmark": benchmark, "secondaryMetrics": {"gc.alloc.rate.norm": {"score": bytes_per_op}}}
    if params is not None:
        entry["params"] = params
    return entry


class MeasurementsTest(unittest.TestCase):
    def test_benchmark_without_params_is_named_alone(self) -> None:
        self.assertEqual(measurements([result("a.B.run", 0.0001)]), {"a.B.run": 0.0001})

    def test_each_param_combination_is_its_own_entry(self) -> None:
        results = [
            result("a.B.run", 1.0, {"size": "10", "listeners": "1"}),
            result("a.B.run", 2.0, {"size": "100", "listeners": "1"}),
        ]
        expected = {"a.B.run listeners=1 size=10": 1.0, "a.B.run listeners=1 size=100": 2.0}
        self.assertEqual(measurements(results), expected)


class CompareTest(unittest.TestCase):
    def test_noise_on_a_zero_baseline_passes(self) -> None:
        code, lines = compare({"a.B.run": 0}, {"a.B.run": 0.0005})
        self.assertEqual(code, 0)
        self.assertTrue(lines[0].startswith("ok"))

    def test_one_object_per_operation_fails(self) -> None:
        code, lines = compare({"a.B.run": 0}, {"a.B.run": 16.0})
        self.assertEqual(code, 1)
        self.assertIn("limit", lines[0])

    def test_increase_within_tolerance_passes(self) -> None:
        self.assertEqual(compare({"a.B.run": 40}, {"a.B.run": 40 + TOLERANCE})[0], 0)

    def test_increase_above_tolerance_fails(self) -> None:
        self.assertEqual(compare({"a.B.run": 40}, {"a.B.run": 40 + TOLERANCE + 0.01})[0], 1)

    def test_decrease_passes(self) -> None:
        self.assertEqual(compare({"a.B.run": 40}, {"a.B.run": 0.001})[0], 0)

    def test_benchmark_missing_from_baseline_fails(self) -> None:
        code, lines = compare({}, {"a.B.run": 0.0})
        self.assertEqual(code, 1)
        self.assertIn("not in the baseline", lines[0])

    def test_baseline_entry_not_measured_fails(self) -> None:
        code, lines = compare({"a.B.run": 0}, {})
        self.assertEqual(code, 1)
        self.assertIn("not measured", lines[0])


if __name__ == "__main__":
    unittest.main()
