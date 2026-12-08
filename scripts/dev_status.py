"""Opens an issue when the build of a push to dev fails, and holds other PRs into dev until it passes again.

The open issue titled TITLE, labeled `type: bug` and written by GitHub Actions is the record that dev is red. The
script finds it by listing open issues with that label, because gh's author filter for apps isn't documented. Only
this script writes it:
`alert` opens it or comments on it when the build fails, and closes it when the build passes. Each PR into dev
gets the `dev-build` commit status, which the dev ruleset requires. It fails while that issue is open, except on a
PR that links the issue with a closing keyword, so the fix can merge.

Usage:
    dev_status.py alert SHA RUN_URL RESULT...   after the build of a push to dev; sets the status of every open PR
    dev_status.py gate NUMBER HEAD              when a PR into dev opens or changes; sets the status of its head

Each RESULT is the result of one required build job. The build fails if any of them failed and passes if all of
them passed. Any other mix changes nothing, and so does a build of a commit that is no longer the tip of dev,
because the build of the tip reports instead. Needs gh, logged in through GH_TOKEN, and GITHUB_REPOSITORY.
"""

import json
import os
import subprocess
import sys

CONTEXT = "dev-build"
TITLE = "Build fails on dev"
LABELS = "type: bug,area: build,agent-ready"
BOT = ("app/github-actions", "github-actions[bot]")


def find_alert(issues: list[dict]) -> int | None:
    numbers = [issue["number"] for issue in issues if issue["title"] == TITLE and issue["author"]["login"] in BOT]
    return min(numbers, default=None)


def pr_state(alert: int | None, linked: list[int]) -> tuple[str, str]:
    if alert is None:
        return "success", "The last build of dev passed"
    if alert in linked:
        return "success", f"Links #{alert}, so it can merge while dev is red"
    return "failure", f"dev is red; merges wait until the PR that links #{alert} fixes it"


def build_result(results: list[str]) -> str:
    if "failure" in results:
        return "failure"
    if results and all(result == "success" for result in results):
        return "success"
    return "incomplete"


def alert_action(result: str, is_tip: bool, alert: int | None) -> str | None:
    if result not in ("success", "failure") or not is_tip:
        return None
    if result == "failure":
        return "comment" if alert else "open"
    return "close" if alert else "refresh"


def issue_body(sha: str, run_url: str) -> str:
    return (f"The build of {sha} on `dev` failed: {run_url}\n\n"
            "Until `dev` builds again, the `dev-build` status fails on every other PR into `dev`, so they don't"
            " merge. A PR that links this issue with `Closes #<number>` is exempt. See"
            " CONTRIBUTING.md#workflow.\n\n"
            "## Acceptance criteria\n\n"
            "- [ ] The `build` workflow passes on `dev`.\n")


def gh(*args: str) -> str:
    return subprocess.run(("gh", *args), check=True, capture_output=True, text=True, encoding="utf-8").stdout


def open_alert(repo: str) -> int | None:
    issues = json.loads(gh("issue", "list", "-R", repo, "--state", "open", "--label", "type: bug", "--limit", "500",
                           "--json", "number,title,author"))
    return find_alert(issues)


def set_status(repo: str, sha: str, alert: int | None, linked: list[int]) -> None:
    state, description = pr_state(alert, linked)
    gh("api", f"repos/{repo}/statuses/{sha}", "-f", f"state={state}", "-f", f"context={CONTEXT}",
       "-f", f"description={description}")


def numbers(repo: str, references: list[dict]) -> list[int]:
    return [reference["number"] for reference in references
            if f"{reference['repository']['owner']['login']}/{reference['repository']['name']}".lower() == repo.lower()]


def alert(repo: str, sha: str, run_url: str, *results: str) -> int:
    result = build_result(list(results))
    tip = gh("api", f"repos/{repo}/branches/dev", "--jq", ".commit.sha").strip()
    current = open_alert(repo)
    action = alert_action(result, sha == tip, current)
    if action is None:
        print(f"Build result {result} for {sha}, dev tip {tip}: nothing to change")
        return 0
    if action == "open":
        url = gh("issue", "create", "-R", repo, "--title", TITLE, "--label", LABELS, "--body", issue_body(sha, run_url))
        current = int(url.strip().rsplit("/", 1)[1])
    elif action == "comment":
        gh("issue", "comment", str(current), "-R", repo, "--body", f"The build of {sha} failed too: {run_url}")
    elif action == "close":
        gh("issue", "close", str(current), "-R", repo, "--comment", f"The build of {sha} passed: {run_url}")
        current = None
    prs = json.loads(gh("pr", "list", "-R", repo, "--base", "dev", "--state", "open", "--limit", "500",
                        "--json", "number,headRefOid,closingIssuesReferences"))
    failed = []
    for pr in prs:
        try:
            set_status(repo, pr["headRefOid"], current, numbers(repo, pr["closingIssuesReferences"]))
        except subprocess.CalledProcessError as error:
            failed.append(pr["number"])
            print(f"#{pr['number']}: setting {CONTEXT} failed: {error.stderr}")
    return 1 if failed else 0


def gate(repo: str, number: str, head: str) -> int:
    pr = json.loads(gh("pr", "view", number, "-R", repo, "--json", "closingIssuesReferences"))
    set_status(repo, head, open_alert(repo), numbers(repo, pr["closingIssuesReferences"]))
    return 0


def main() -> int:
    repo = os.environ["GITHUB_REPOSITORY"]
    if sys.argv[1] == "alert":
        return alert(repo, *sys.argv[2:])
    return gate(repo, *sys.argv[2:4])


if __name__ == "__main__":
    sys.exit(main())
