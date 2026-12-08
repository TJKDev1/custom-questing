# Agent instructions

Follow these files exactly. They override your defaults.

- [docs/DESIGN.md](docs/DESIGN.md): what we're building and why. Don't contradict it; if a task needs a different decision, say so and update the doc in the same change.
- [docs/FORMAT.md](docs/FORMAT.md): the quest file format, data model, tasks, rewards and quest text.
- [docs/FEATURES.md](docs/FEATURES.md): every feature and its track. Code for an experimental feature goes in `common-exp/`, never `common/`.
- [docs/EDITORS.md](docs/EDITORS.md) and [docs/RELEASES.md](docs/RELEASES.md): editors and security; experimental features, branches and versions.
- [docs/COMPAT.md](docs/COMPAT.md): mod integrations. Before writing integration code, check whether a generic task or an existing extension point already covers the case.
- [docs/CODE_STYLE.md](docs/CODE_STYLE.md): code rules.
- [docs/DOCS_STYLE.md](docs/DOCS_STYLE.md): writing rules for docs, comments, commit messages and PR descriptions.

Things agents get wrong most often here:

- Adding comments that restate the code, Javadoc outside `..api..`, or section banners. Don't.
- Adding helpers, interfaces or config options nobody asked for. Write the smallest change.
- Writing docs with an intro, a summary, or any word in the DOCS_STYLE banned table. Run `vale` and `python scripts/check_docs.py` on every Markdown file you touch and fix every error before finishing.
- Referencing a loader or compat mod from `common`. See the boundary rules in CODE_STYLE.
- Importing `GuiGraphics` outside `..client.render..`, or using Yarn names. See the porting rules in CODE_STYLE.
- Guessing Minecraft, NeoForge, Fabric or mod APIs from memory. Read the sources for the version pinned in `gradle/libs.versions.toml`; see CODE_STYLE.
- Changing lint configs, ArchUnit tests, benchmark budgets or fixtures to make a check pass. Fix the code instead; those files need the owner's review.
- Adding the `owner-approved` label, setting the `review` status by hand, or merging a PR some other way than auto-merge. After opening a PR, run `python -I scripts/review_pr.py <number>`, then `gh pr merge <number> --squash --auto`, and leave it. Release and sync PRs use `gh pr merge <number> --merge --auto` instead, because [RELEASES.md](docs/RELEASES.md#branches) keeps merge commits for them. Never review your own PR in the session that wrote it; the script starts a separate one.
