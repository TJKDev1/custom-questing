"""Fails when a JMH benchmark allocates more bytes per operation than its committed baseline.

Reads `gc.alloc.rate.norm` from the JSON that `./gradlew :common:jmhAllocations` writes. A benchmark with parameters
is one entry per combination, named like `pkg.Class.method listeners=10`. The baseline lives under a `benchmarks`
directory, which CODEOWNERS guards, so changing it needs the owner's approval.

TOLERANCE covers JMH's own allocations, which the GC profiler counts and spreads over the operations of an
iteration. See CONTRIBUTING.md#allocation-check for the runs it comes from. The smallest object on a 64-bit JVM is 16
bytes, so a path that allocates one object every 150 operations still fails.

Usage: check_allocations.py BASELINE RESULTS
"""

import json
import sys

METRIC = "gc.alloc.rate.norm"
TOLERANCE = 0.1


def measurements(results: list[dict]) -> dict[str, float]:
    measured = {}
    for result in results:
        params = sorted(result.get("params", {}).items())
        name = " ".join([result["benchmark"], *(f"{key}={value}" for key, value in params)])
        measured[name] = result["secondaryMetrics"][METRIC]["score"]
    return measured


def compare(baseline: dict[str, float], measured: dict[str, float]) -> tuple[int, list[str]]:
    failed = False
    lines = []
    for name in sorted(baseline.keys() | measured.keys()):
        if name not in measured:
            failed = True
            lines.append(f"FAIL  {name}: in the baseline but not measured. Remove it from the baseline.")
            continue
        bytes_per_op = measured[name]
        if name not in baseline:
            failed = True
            lines.append(f"FAIL  {name}: {bytes_per_op:.4f} B/op, not in the baseline. Add it.")
            continue
        limit = baseline[name] + TOLERANCE
        if bytes_per_op > limit:
            failed = True
            lines.append(f"FAIL  {name}: {bytes_per_op:.4f} B/op, baseline {baseline[name]:g}, limit {limit:g}")
        else:
            lines.append(f"ok    {name}: {bytes_per_op:.4f} B/op, baseline {baseline[name]:g}")
    return int(failed), lines


def main() -> int:
    with open(sys.argv[1], encoding="utf-8") as file:
        baseline = json.load(file)
    with open(sys.argv[2], encoding="utf-8") as file:
        measured = measurements(json.load(file))
    code, lines = compare(baseline, measured)
    print("\n".join(lines))
    return code


if __name__ == "__main__":
    sys.exit(main())
