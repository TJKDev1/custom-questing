"""Fails when a PR changes a file listed in .github/CODEOWNERS without the owner-approved label.

CI runs the copy of this script and of CODEOWNERS from the PR's base branch, so a PR can't loosen its own check.
There are no exemptions: an earlier version let action version bumps through, and every attempt to define a safe
bump left a bypass. Paths match without regard to case, because Windows checkouts treat CLAUDE.md and claude.md
as the same file.

Usage: check_guardrails.py CODEOWNERS CHANGED_NAMES LABELS
    CHANGED_NAMES  output of `git diff --no-renames --name-only -z`
    LABELS         comma-separated PR labels
"""

import sys


def patterns(codeowners: str) -> list[str]:
    rules = []
    for line in codeowners.splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            rules.append(line.split()[0])
    return rules


def matches(pattern: str, path: str) -> bool:
    pattern, path = pattern.lower(), path.lower()
    if pattern.startswith("**/"):
        name = pattern[3:]
        return f"/{name}" in f"/{path}" if name.endswith("/") else path.endswith(f"/{name}") or path == name
    anchored = pattern.lstrip("/")
    return path.startswith(anchored) if anchored.endswith("/") else path == anchored


def guarded_paths(rules: list[str], changed: list[str]) -> list[str]:
    return sorted(path for path in changed if any(matches(rule, path) for rule in rules))


def main() -> int:
    codeowners_path, changed_path, labels = sys.argv[1], sys.argv[2], sys.argv[3].split(",")
    with open(codeowners_path, encoding="utf-8") as file:
        rules = patterns(file.read())
    with open(changed_path, encoding="utf-8") as file:
        changed = [name for name in file.read().split("\0") if name]
    guarded = guarded_paths(rules, changed)
    if not guarded:
        print("No guardrail files changed.")
        return 0
    print("Guardrail files changed:\n  " + "\n  ".join(guarded))
    if "owner-approved" in labels:
        print("The owner-approved label is present.")
        return 0
    print("This PR needs the owner-approved label, which only the owner applies. See CONTRIBUTING.md.")
    return 1


if __name__ == "__main__":
    sys.exit(main())
