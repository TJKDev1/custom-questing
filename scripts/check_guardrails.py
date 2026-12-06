"""Fails when a PR changes a file listed in .github/CODEOWNERS without the owner-approved label.

CI runs the copy of this script and of CODEOWNERS from the PR's base branch, so a PR can't loosen its own check.
A diff that only bumps action versions passes without the label: every changed line pairs a removed
`uses: owner/action@old` with an added `uses: owner/action@new` for the same action at the same place.
That lets Dependabot's updates through without trusting who opened the PR.

Usage: check_guardrails.py CODEOWNERS CHANGED_NAMES DIFF LABELS
    CHANGED_NAMES  output of `git diff --no-renames --name-only -z`
    DIFF           output of `git diff --no-renames -U0`
    LABELS         comma-separated PR labels
"""

import re
import sys

USES = re.compile(r"^(?P<prefix>\s*(?:-\s+)?uses:\s+)(?P<action>[^@\s]+)@(?P<ref>\S+)\s*$")


def patterns(codeowners: str) -> list[str]:
    rules = []
    for line in codeowners.splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            rules.append(line.split()[0])
    return rules


def matches(pattern: str, path: str) -> bool:
    if pattern.startswith("**/"):
        name = pattern[3:]
        return f"/{name}" in f"/{path}" if name.endswith("/") else path.endswith(f"/{name}") or path == name
    anchored = pattern.lstrip("/")
    return path.startswith(anchored) if anchored.endswith("/") else path == anchored


def hunks(diff: str) -> list[tuple[list[str], list[str]]]:
    """Returns (removed, added) content lines per hunk. Header lines before a file's first @@ are skipped."""
    result: list[tuple[list[str], list[str]]] = []
    in_hunk = False
    for line in diff.splitlines():
        if line.startswith("diff --git "):
            in_hunk = False
        elif line.startswith("@@"):
            in_hunk = True
            result.append(([], []))
        elif in_hunk and line[:1] == "-":
            result[-1][0].append(line[1:])
        elif in_hunk and line[:1] == "+":
            result[-1][1].append(line[1:])
        elif in_hunk and line[:1] not in (" ", "\\"):
            in_hunk = False
    return result


def only_action_bumps(diff: str) -> bool:
    found = hunks(diff)
    if not found:
        return False
    for removed, added in found:
        if len(removed) != len(added) or not removed:
            return False
        for old, new in zip(removed, added):
            before, after = USES.match(old), USES.match(new)
            if not before or not after:
                return False
            if before["prefix"] != after["prefix"] or before["action"] != after["action"]:
                return False
            if before["ref"] == after["ref"]:
                return False
    return True


def guarded_paths(rules: list[str], changed: list[str]) -> list[str]:
    return sorted(path for path in changed if any(matches(rule, path) for rule in rules))


def main() -> int:
    codeowners_path, changed_path, diff_path, labels = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4].split(",")
    with open(codeowners_path, encoding="utf-8") as file:
        rules = patterns(file.read())
    with open(changed_path, encoding="utf-8") as file:
        changed = [name for name in file.read().split("\0") if name]
    guarded = guarded_paths(rules, changed)
    if not guarded:
        print("No guardrail files changed.")
        return 0
    print("Guardrail files changed:\n  " + "\n  ".join(guarded))
    with open(diff_path, encoding="utf-8") as file:
        if only_action_bumps(file.read()):
            print("The diff only bumps action versions; no label needed.")
            return 0
    if "owner-approved" in labels:
        print("The owner-approved label is present.")
        return 0
    print("This PR needs the owner-approved label, which only the owner applies. See CONTRIBUTING.md.")
    return 1


if __name__ == "__main__":
    sys.exit(main())
