"""Fails when a PR adds suppressions and its head commit lacks the owner's approval. See docs/CODE_STYLE.md.

CI runs the copy of this script from the PR's base branch, so a PR can't loosen its own check. It reads files from
git objects and never checks out or runs the PR's code. It compares the base branch's tip with the tree that merging
the PR into it gives, so the count is what the merge would add to the base branch. Comparing with the merge base
instead would let a PR that repeats a removal already on the base branch add a suppression for free.

Approval works as for guardrail files: the owner's allow-suppression label and a successful `suppression-approval`
commit status on the head commit, which the guardrails workflow sets when the owner adds the label.

Each marker that switches a check off counts once, and each name in a @SuppressWarnings counts once, so adding a
name to an existing annotation raises the count too.

Usage: count_suppressions.py BASE HEAD APPROVAL_STATE LABELS
    BASE, HEAD      the base branch's tip and the PR's head
    APPROVAL_STATE  state of the head commit's suppression-approval status, or "none"
    LABELS          comma-separated PR labels
"""

import re
import subprocess
import sys

SUPPRESS_WARNINGS = re.compile(
    r'@\s*(?:java\s*\.\s*lang\s*\.\s*)?SuppressWarnings\s*\(((?:"(?:[^"\\]|\\.)*"|[^)"])*)\)')
STRING = re.compile(r'"(?:[^"\\]|\\.)*"')
STRING_OR_COMMENT = re.compile(r"""("(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*')|//[^\n]*|/\*.*?\*/""", re.DOTALL)
JAVA = [re.compile(r"CHECKSTYLE\s*[:.]\s*(?:OFF|SUPPRESS)", re.IGNORECASE), re.compile(r"spotless:off"),
        re.compile(r"@\s*(?:org\.jspecify\.annotations\.)?NullUnmarked\b")]
SCRIPT = [re.compile(r"biome-ignore"), re.compile(r"@ts-(?:ignore|expect-error|nocheck)\b")]
VALE_IN_CODE = re.compile(r'\bvale\s+(?:off\b|(?:"(?:[^"\\]|\\.)*"|[^=\n"])*=\s*no\b)', re.IGNORECASE)
VALE_IN_MARKDOWN = re.compile(r'<!--\s*vale\s+(?:off\b|(?:"(?:[^"\\]|\\.)*"|[^=>"])*=\s*no\b)', re.IGNORECASE)
SCRIPT_EXTENSIONS = (".ts", ".tsx", ".mts", ".cts", ".js", ".jsx", ".mjs", ".cjs")


def names_in(arguments: str) -> int:
    elements = STRING.sub('""', arguments).split(",")
    return max(1, sum(1 for element in elements if element.strip(" \t\r\n{}")))


def count(path: str, text: str) -> int:
    name = path.lower()
    if name.endswith(".java"):
        code = STRING_OR_COMMENT.sub(lambda match: match.group(1) or " ", text)
        names = sum(names_in(arguments) for arguments in SUPPRESS_WARNINGS.findall(code))
        return names + sum(len(marker.findall(text)) for marker in JAVA) + len(VALE_IN_CODE.findall(text))
    if name.endswith(SCRIPT_EXTENSIONS):
        return sum(len(marker.findall(text)) for marker in SCRIPT) + len(VALE_IN_CODE.findall(text))
    if name.endswith(".md"):
        return len(VALE_IN_MARKDOWN.findall(text))
    return 0


def counted(path: str) -> bool:
    return path.lower().endswith((".java", ".md", *SCRIPT_EXTENSIONS))


def git(*args: str, data: bytes | None = None) -> bytes:
    return subprocess.run(("git", *args), input=data, check=True, capture_output=True).stdout


def counts_at(commit: str) -> dict[str, int]:
    blobs = []
    for entry in git("ls-tree", "-r", "-z", commit).split(b"\0"):
        if not entry:
            continue
        info, path = entry.split(b"\t", 1)
        _, kind, oid = info.split(b" ")
        if kind == b"blob" and counted(path.decode("utf-8", "replace")):
            blobs.append((path.decode("utf-8", "replace"), oid))
    output = git("cat-file", "--batch", data=b"".join(oid + b"\n" for _, oid in blobs))
    counts, offset = {}, 0
    for path, _ in blobs:
        header_end = output.index(b"\n", offset)
        size = int(output[offset:header_end].split(b" ")[2])
        text = output[header_end + 1:header_end + 1 + size].decode("utf-8", "replace")
        offset = header_end + 2 + size
        if found := count(path, text):
            counts[path] = found
    return counts


def merged_tree(base: str, head: str) -> str | None:
    try:
        return git("merge-tree", "--write-tree", base, head).split()[0].decode()
    except subprocess.CalledProcessError:
        return None


def is_approved(approval_state: str, labels: list[str]) -> bool:
    return approval_state == "success" and "allow-suppression" in labels


def decide(base: dict[str, int], head: dict[str, int], approved: bool) -> tuple[int, str]:
    before, after = sum(base.values()), sum(head.values())
    if after <= before:
        return 0, f"Suppressions: {before} on the base branch, {after} after the merge."
    raised = sorted(f"{path}: {base.get(path, 0)} -> {found}" for path, found in head.items()
                    if found > base.get(path, 0))
    listing = f"Suppressions rise from {before} to {after}:\n  " + "\n  ".join(raised)
    if approved:
        return 0, listing + "\nThe owner allowed them for this commit."
    return 1, listing + ("\nThe owner hasn't allowed them for this commit. Remove them, or ask the owner for the"
                         " allow-suppression label. See docs/CODE_STYLE.md.")


def main() -> int:
    tree = merged_tree(sys.argv[1], sys.argv[2])
    if tree is None:
        print("The PR doesn't merge cleanly into its base branch. Rebase it, and the count runs again.")
        return 1
    code, message = decide(counts_at(sys.argv[1]), counts_at(tree), is_approved(sys.argv[3], sys.argv[4].split(",")))
    print(message)
    return code


if __name__ == "__main__":
    sys.exit(main())
