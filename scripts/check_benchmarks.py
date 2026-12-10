"""Judges a run of the nightly `benchmarks` workflow against the timing budgets and the nights before it.

Reads the `jmh.json` artifact of the run and of earlier scheduled runs on dev, which GitHub keeps for 90 days. A
benchmark breaches when its mean time per operation is above its entry in BUDGETS, the budgets in
docs/DESIGN.md#budgets that a JMH benchmark measures. An entry missing from the results is reported too, so renaming
a benchmark can't turn its check off. docs/DESIGN.md#measuring sets the three nights and the 10% for GitHub's runner;
the baseline is this script's choice. A benchmark slows down when each of the last NIGHTS runs is more than SLOWDOWN
above the median of up to BASELINE runs before them. The median needs at least NIGHTS runs, so one fast night can't
make the next three look slow. A slowdown that lasts long enough becomes most of the baseline, and the script stops
reporting it.

Writes the findings to the job summary. On a scheduled run with a breach or a slowdown, opens the issue titled TITLE,
or comments on it if it's open. The script never closes it.

Usage: check_benchmarks.py RUN_ID EVENT
Needs gh, logged in through GH_TOKEN with `actions: read` and `issues: write`, and GITHUB_REPOSITORY.
"""

import json
import os
import statistics
import subprocess
import sys
import tempfile
from pathlib import Path

BUDGETS = {"io.github.tjkdev1.customquesting.pack.ReloadBenchmark.reloadChanged": 1000.0}
SLOWDOWN = 0.10
NIGHTS = 3
BASELINE = 7
UNITS = {"ns/op": 1e-6, "us/op": 1e-3, "ms/op": 1.0, "s/op": 1000.0}
TITLE = "Nightly benchmarks are over budget or slower"
LABELS = "type: bug,perf"
BOT = ("app/github-actions", "github-actions[bot]")


def measurements(results: list[dict]) -> dict[str, float]:
    measured = {}
    for result in results:
        params = sorted(result.get("params", {}).items())
        name = " ".join([result["benchmark"], *(f"{key}={value}" for key, value in params)])
        metric = result["primaryMetric"]
        measured[name] = metric["score"] * UNITS[metric["scoreUnit"]]
    return measured


def short(name: str) -> str:
    benchmark, _, params = name.partition(" ")
    return " ".join(filter(None, [".".join(benchmark.split(".")[-2:]), params]))


def breaches(measured: dict[str, float]) -> list[str]:
    found = []
    for name, budget in sorted(BUDGETS.items()):
        if name not in measured:
            found.append(f"{short(name)}: has a budget of {budget:g} ms but wasn't measured. Fix BUDGETS.")
        elif measured[name] > budget:
            found.append(f"{short(name)}: {measured[name]:.4g} ms, budget {budget:g} ms")
    return found


def slowdowns(nights: list[dict[str, float]]) -> list[str]:
    found = []
    for name in sorted(nights[-1] if nights else {}):
        values = [night[name] for night in nights if name in night]
        recent, earlier = values[-NIGHTS:], values[:-NIGHTS][-BASELINE:]
        if len(recent) < NIGHTS or len(earlier) < NIGHTS:
            continue
        median = statistics.median(earlier)
        if all(value > median * (1 + SLOWDOWN) for value in recent):
            times = ", ".join(f"{value:.4g}" for value in recent)
            found.append(f"{short(name)}: {times} ms on the last {NIGHTS} nights, median {median:.4g} ms"
                         f" over the {len(earlier)} before")
    return found


def summary(findings: list[str]) -> str:
    lines = [f"- {finding}" for finding in findings] or ["No budget breached, and nothing slowed down."]
    return "\n".join(["## Nightly benchmarks on GitHub's runner", "", *lines]) + "\n"


def issue_body(findings: list[str], run_url: str) -> str:
    return (f"The nightly benchmarks breached a budget in docs/DESIGN.md#budgets, or slowed down for {NIGHTS}"
            f" nights in a row: {run_url}\n\n" + "".join(f"- {finding}\n" for finding in findings) +
            "\nSee scripts/check_benchmarks.py for how a slowdown is judged.\n\n## Acceptance criteria\n\n"
            "- [ ] Each benchmark listed above is back under its budget and its earlier times, or docs/DESIGN.md"
            " explains why not.\n")


def find_alert(issues: list[dict]) -> int | None:
    numbers = [issue["number"] for issue in issues if issue["title"] == TITLE and issue["author"]["login"] in BOT]
    return min(numbers, default=None)


def gh(*args: str) -> str:
    return subprocess.run(("gh", *args), check=True, capture_output=True, text=True, encoding="utf-8").stdout


def download(repo: str, run_id: str, folder: Path) -> dict[str, float] | None:
    target = folder / run_id
    try:
        gh("run", "download", run_id, "-R", repo, "-p", "jmh-*", "-D", str(target))
    except subprocess.CalledProcessError as error:
        print(f"Run {run_id} has no results to read: {error.stderr.strip()}")
        return None
    files = sorted(target.rglob("jmh.json"))
    if not files:
        return None
    return measurements(json.loads(files[0].read_text(encoding="utf-8")))


def history(repo: str, folder: Path) -> list[dict[str, float]]:
    runs = json.loads(gh("run", "list", "-R", repo, "--workflow", "benchmarks.yml", "--branch", "dev", "--event",
                         "schedule", "--status", "completed", "--limit", str(NIGHTS + BASELINE),
                         "--json", "databaseId,createdAt"))
    nights = []
    for run in sorted(runs, key=lambda run: run["createdAt"]):
        measured = download(repo, str(run["databaseId"]), folder)
        if measured is not None:
            nights.append(measured)
    return nights


def main() -> int:
    run_id, event = sys.argv[1:3]
    repo = os.environ["GITHUB_REPOSITORY"]
    run_url = f"{os.environ.get('GITHUB_SERVER_URL', 'https://github.com')}/{repo}/actions/runs/{run_id}"
    with tempfile.TemporaryDirectory() as temp:
        folder = Path(temp)
        current = download(repo, run_id, folder)
        if current is None:
            return 1
        nights = [*history(repo, folder), current]
    findings = breaches(current) + slowdowns(nights)
    report = summary(findings)
    summary_file = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_file:
        with open(summary_file, "a", encoding="utf-8") as file:
            file.write(report)
    print(report)
    if not findings or event != "schedule":
        return 0
    issues = json.loads(gh("issue", "list", "-R", repo, "--state", "open", "--label", "perf", "--limit", "500",
                           "--json", "number,title,author"))
    alert = find_alert(issues)
    if alert is None:
        gh("issue", "create", "-R", repo, "--title", TITLE, "--label", LABELS, "--body", issue_body(findings, run_url))
    else:
        gh("issue", "comment", str(alert), "-R", repo, "--body",
           f"Again in {run_url}:\n\n" + "".join(f"- {finding}\n" for finding in findings))
    return 0


if __name__ == "__main__":
    sys.exit(main())
