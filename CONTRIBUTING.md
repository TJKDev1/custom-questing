# Contributing

Read [docs/CODE_STYLE.md](docs/CODE_STYLE.md) and [docs/DOCS_STYLE.md](docs/DOCS_STYLE.md) before your first PR. Reviews enforce both, and CI fails on anything the tools catch.

## Before you open a PR

```sh
vale docs/ README.md CONTRIBUTING.md CLAUDE.md   # word rules
python scripts/check_docs.py                     # structure and links
```

CI also runs commitlint on your commits and Vale on your commit messages and PR description. The Gradle and editor checks get added here when the code skeleton lands.

PRs target `dev`, not `main`; see [docs/RELEASES.md](docs/RELEASES.md#branches).

## What reviewers reject

- Code or docs that break a rule in the style guides, without a suppression and a reason.
- A behavior change with no test.
- A format change that doesn't update the schema, the fixtures, the mod and the editor together.
- A design change that doesn't update [docs/DESIGN.md](docs/DESIGN.md).
- More than one logical change in a PR.
