# Contributing

Read [docs/CODE_STYLE.md](docs/CODE_STYLE.md) and [docs/DOCS_STYLE.md](docs/DOCS_STYLE.md) before your first PR. Reviews enforce both, and CI fails on anything the tools catch.

## Before you open a PR

```sh
vale docs/ README.md CONTRIBUTING.md   # docs rules
```

The Gradle and editor checks get added here when the code skeleton lands.

## What reviewers reject

- Code or docs that break a rule in the style guides, without a suppression and a reason.
- A behavior change with no test.
- A format change that doesn't update the schema, the fixtures, the mod and the editor together.
- A design change that doesn't update [docs/DESIGN.md](docs/DESIGN.md).
- More than one logical change in a PR.
