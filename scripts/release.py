"""Drafts release notes, and checks a release tag before the release workflow publishes it.

Usage:
    release.py draft            prints the feat, fix and perf commits since the newest v* tag, as Markdown
    release.py check TAG NOTES  fails unless TAG is vMAJOR.MINOR.PATCH on main and CHANGELOG.md has notes under
                                `## MAJOR.MINOR.PATCH`; writes those notes to NOTES and prints `version=` and
                                `minecraft=` lines for GITHUB_OUTPUT

Tags sit on main's merge commits, which dev doesn't contain, so `git describe` on dev can't find the last one.
Run from the repository root.
"""

import re
import subprocess
import sys
import tomllib

SECTIONS = (("Features", "feat"), ("Fixes", "fix"), ("Performance", "perf"))
SUBJECT = re.compile(r"(?P<type>[a-z]+)(?:\((?P<scope>[^)]*)\))?!?: (?P<text>.+)")
VERSION = re.compile(r"v(\d+\.\d+\.\d+)")


def git(*args: str) -> str:
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout


def draft(last: str | None, subjects: list[str]) -> str:
    groups: dict[str, list[str]] = {kind: [] for _, kind in SECTIONS}
    for subject in subjects:
        match = SUBJECT.fullmatch(subject)
        if match and match["type"] in groups:
            scope = f"{match['scope']}: " if match["scope"] else ""
            groups[match["type"]].append(f"- {scope}{match['text']}")
    lines = [f"Commits since {last or 'the first commit'}. Edit, then add under `## <version>` in CHANGELOG.md.", ""]
    lines.append("```markdown")
    for title, kind in SECTIONS:
        if groups[kind]:
            lines += [f"### {title}", "", *groups[kind], ""]
    lines.append("```")
    return "\n".join(lines)


def version_of(tag: str) -> str | None:
    match = VERSION.fullmatch(tag)
    return match[1] if match else None


def notes_for(changelog: str, version: str) -> str:
    notes = []
    found = False
    for line in changelog.splitlines():
        if line.startswith("## "):
            found = line == f"## {version}"
        elif found:
            notes.append(line)
    return "\n".join(notes).strip()


def main() -> int:
    if sys.argv[1:] == ["draft"]:
        tags = git("tag", "--list", "v*", "--sort=-v:refname").split()
        last = tags[0] if tags else None
        subjects = git("log", "--no-merges", "--format=%s", f"{last}..HEAD" if last else "HEAD").splitlines()
        print(draft(last, subjects))
        return 0
    if len(sys.argv) != 4 or sys.argv[1] != "check":
        print(__doc__, file=sys.stderr)
        return 2
    tag, notes_path = sys.argv[2], sys.argv[3]
    version = version_of(tag)
    if version is None:
        print(f"{tag} is not vMAJOR.MINOR.PATCH", file=sys.stderr)
        return 1
    if subprocess.run(["git", "merge-base", "--is-ancestor", tag, "origin/main"]).returncode != 0:
        print(f"{tag} is not on main", file=sys.stderr)
        return 1
    with open("CHANGELOG.md", encoding="utf-8") as file:
        notes = notes_for(file.read(), version)
    if not notes:
        print(f"CHANGELOG.md has no notes under ## {version}", file=sys.stderr)
        return 1
    with open(notes_path, "w", encoding="utf-8") as file:
        file.write(notes + "\n")
    with open("gradle/libs.versions.toml", "rb") as file:
        minecraft = tomllib.load(file)["versions"]["minecraft"]
    print(f"version={version}")
    print(f"minecraft={minecraft}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
