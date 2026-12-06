"""Fails when a PR changes a file listed in .github/CODEOWNERS without the owner-approved label.

CI runs the copy of this script and of CODEOWNERS from the PR's base branch, so a PR can't loosen its own check.
A diff whose every changed line bumps an action version (`uses: owner/action@ref`) passes without the label,
which lets Dependabot's updates through without trusting who opened the PR.
"""

import re
import sys

USES_BUMP = re.compile(r"^[+-]\s*(-\s+)?uses:\s+\S+@\S+\s*$")


def only_action_bumps(diff: str) -> bool:
    changed = [line for line in diff.splitlines()
               if line[:1] in "+-" and not line.startswith(("+++", "---"))]
    return bool(changed) and all(USES_BUMP.match(line) for line in changed)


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


def main() -> int:
    codeowners_path, changed_path, diff_path, labels = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4].split(",")
    with open(codeowners_path, encoding="utf-8") as file:
        rules = patterns(file.read())
    with open(changed_path, encoding="utf-8") as file:
        changed = [line.strip() for line in file if line.strip()]
    guarded = sorted(path for path in changed if any(matches(rule, path) for rule in rules))
    if not guarded:
        print("No guardrail files changed.")
        return 0
    print("Guardrail files changed:\n  " + "\n  ".join(guarded))
    with open(diff_path, encoding="utf-8") as file:
        if only_action_bumps(file.read()):
            print("Every changed line bumps an action version; no label needed.")
            return 0
    if "owner-approved" in labels:
        print("The owner-approved label is present.")
        return 0
    print("This PR needs the owner-approved label, which only the owner applies. See CONTRIBUTING.md.")
    return 1


if __name__ == "__main__":
    sys.exit(main())
