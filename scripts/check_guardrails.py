"""Fails when a PR changes a file listed in .github/CODEOWNERS and its head commit lacks the owner's approval.

CI runs the copy of this script and of CODEOWNERS from the PR's base branch, so a PR can't loosen its own check.
Approval is an `owner-approval` commit status, which the guardrails workflow sets on the head commit when the owner
adds the owner-approved label. A new commit has no approval until the owner adds the label again.

There are no exemptions: an earlier version let action version bumps through, and every attempt to define a safe
bump left a bypass. Paths match without regard to case, because Windows checkouts treat CLAUDE.md and claude.md
as the same file. A CODEOWNERS pattern this script doesn't implement fails the check instead of guarding nothing.

Usage: check_guardrails.py CODEOWNERS CHANGED_NAMES APPROVED
    CHANGED_NAMES  output of `git diff --no-renames --name-only -z`
    APPROVED       "true" if the head commit has a successful owner-approval status
"""

import sys


class UnsupportedPattern(ValueError):
    pass


def supported(pattern: str) -> bool:
    if pattern.startswith("**/"):
        rest = pattern[3:]
    elif pattern.startswith("/"):
        rest = pattern[1:]
    else:
        return False
    return bool(rest.strip("/")) and not any(char in rest for char in "*?[]!\\")


def patterns(codeowners: str) -> list[str]:
    rules = []
    for line in codeowners.splitlines():
        line = line.split("#", 1)[0].strip()
        if not line:
            continue
        pattern = line.split()[0]
        if not supported(pattern):
            raise UnsupportedPattern(pattern)
        rules.append(pattern)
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


def decide(guarded: list[str], approved: bool) -> tuple[int, str]:
    if not guarded:
        return 0, "No guardrail files changed."
    listing = "Guardrail files changed:\n  " + "\n  ".join(guarded)
    if approved:
        return 0, listing + "\nThe owner approved this commit."
    return 1, listing + ("\nThe owner hasn't approved this commit. The owner adds the owner-approved label to approve"
                         " the current head; after new commits, they remove and add it again. See CONTRIBUTING.md.")


def main() -> int:
    codeowners_path, changed_path, approved = sys.argv[1], sys.argv[2], sys.argv[3] == "true"
    with open(codeowners_path, encoding="utf-8") as file:
        try:
            rules = patterns(file.read())
        except UnsupportedPattern as error:
            print(f"CODEOWNERS pattern '{error}' isn't supported by this check. Use /path, /dir/, **/name or **/dir/.")
            return 1
    with open(changed_path, encoding="utf-8") as file:
        changed = [name for name in file.read().split("\0") if name]
    code, message = decide(guarded_paths(rules, changed), approved)
    print(message)
    return code


if __name__ == "__main__":
    sys.exit(main())
