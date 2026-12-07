"""Structure checks for Markdown that Vale can't express. See docs/DOCS_STYLE.md."""

import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
MAX_LINES = 400
VALE_OFF_ALLOWED = {"docs/DOCS_STYLE.md"}
BANNED_HEADINGS = {"overview", "introduction", "summary", "conclusion", "in summary", "in conclusion"}
HEADING = re.compile(r"^(#{1,6}) (.+)$")
LINK = re.compile(r"\]\(([^)\s#]*)(?:#([^)\s]+))?\)")
VALE_OFF = re.compile(r'<!--\s*vale\s+(?:off\b|(?:"(?:[^"\\]|\\.)*"|[^=>"])*=\s*no\b)', re.IGNORECASE)


def slug(heading: str) -> str:
    text = re.sub(r"[^\w\- ]", "", heading.strip().lower())
    return text.replace(" ", "-")


def markdown_files() -> list[pathlib.Path]:
    skipped = {".git", "node_modules", ".vale"}
    return [p for p in ROOT.rglob("*.md") if not skipped & set(p.relative_to(ROOT).parts)]


def headings_outside_code(text: str) -> list[tuple[int, str, str]]:
    found, in_code = [], False
    for number, line in enumerate(text.splitlines(), 1):
        if line.startswith("```"):
            in_code = not in_code
        elif not in_code and (match := HEADING.match(line)):
            found.append((number, match.group(1), match.group(2)))
    return found


def main() -> int:
    files = markdown_files()
    anchors = {p: {slug(h) for _, _, h in headings_outside_code(p.read_text(encoding="utf-8"))} for p in files}
    errors = []
    for path in files:
        name = path.relative_to(ROOT).as_posix()
        text = path.read_text(encoding="utf-8")
        if text.count("\n") > MAX_LINES:
            errors.append(f"{name}: over {MAX_LINES} lines; split it by reader task")
        if VALE_OFF.search(text) and name not in VALE_OFF_ALLOWED:
            errors.append(f"{name}: Vale comments that turn rules off are only allowed in {sorted(VALE_OFF_ALLOWED)}")
        for number, level, heading in headings_outside_code(text):
            if len(level) > 3:
                errors.append(f"{name}:{number}: heading deeper than ###")
            if heading.strip().lower() in BANNED_HEADINGS:
                errors.append(f"{name}:{number}: '{heading}' section; delete it")
        for target, anchor in LINK.findall(text):
            if target.startswith(("http://", "https://", "mailto:")):
                continue
            resolved = (path.parent / target).resolve() if target else path
            if not resolved.exists():
                errors.append(f"{name}: link to missing file {target}")
            elif anchor and resolved.suffix == ".md" and anchor not in anchors.get(resolved, set()):
                errors.append(f"{name}: link to missing heading {target}#{anchor}")
    for error in errors:
        print(error)
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
