# Releases

Status: draft. How features reach players, how we version and publish, and the milestones to Stable 1.0.

## Stable and experimental features

One build contains both. Experimental features are off unless a book turns them on:

```json
{ "format": 1, "experimental": true }
```

| | Books without `experimental` | Books with `experimental: true` |
|---|---|---|
| Features | Stable track in [FEATURES.md](FEATURES.md) | Stable and experimental tracks |
| File format | Covered by [format migrations](FORMAT.md#versions); never breaks | Experimental fields may change between releases |
| Saves | Always load in later releases | Each release migrates the previous release's data or refuses to load it with a message. Never corrupts a world |

A book without the flag that uses an experimental field or type gets the [bad data](FORMAT.md#bad-data) treatment: the quest is skipped and operators are told to turn the flag on.

Experimental code lives in the `common-exp/` subproject and its loader counterparts. Stable code never imports it; ArchUnit enforces that. Experimental types register through `ServiceLoader` and are active only for flagged books. Experimental features still have tests before they merge, and formats and APIs may change and rough edges are acceptable.

**Promotion to stable.** A feature moves from `common-exp/` to `common/` when:

- It ships in two releases without a format change.
- The web editor supports it, and the in-game editor can edit its fields through forms.
- It has GameTests on every loader it supports, and docs.

## Branches

| Branch | Holds | Builds |
|---|---|---|
| `main` | Released and releasable code. Every commit passes all checks | Releases |
| `dev` | Ongoing work, merged often | Development builds on GitHub only, versioned `1.3.0-dev.17` |

Feature branches start from `dev` and are squash-merged back into it, so each PR is one commit on `dev`. Before each release, `dev` merges into `main` with a merge commit, which keeps both branches on the same commits. Fixes for a released version branch from `main` and merge into `main`; a PR from `main` into `dev` then brings them back with a merge commit. That sync PR is the only PR into `dev` that isn't squashed. Branch rulesets on GitHub allow only these merge methods.

## Versions

Four things are versioned separately:

| What | Scheme | Changes when |
|---|---|---|
| Mod | Semantic versioning, `1.2.0+1.21.1-neoforge` | Every release; the suffix names the Minecraft version and loader |
| API artifact | Semantic versioning | The API changes. A major bump breaks frozen parts; `@ApiStatus.Experimental` parts can change in any release |
| File format | Integer in the book file and in every chapter file | The format changes incompatibly; see [FORMAT.md](FORMAT.md#versions) |
| Network protocol | Integer | Packets change; see [DESIGN.md](DESIGN.md#sync) |

## Publishing

- Before `dev` merges into `main` for a release, the benchmarks run on the [reference machine](DESIGN.md#measuring) against the last release. A regression over 5% blocks the release until it's fixed or explained in the release notes.
- Releases build from a tag on `main` and publish to Modrinth and CurseForge from CI, for both loaders.
- The API artifact publishes to Maven Central through the Sonatype Central Portal. The `io.github.tjkdev1` namespace is verified through the GitHub account, and consumers need no extra repository or credentials, unlike with GitHub Packages.
- Release notes come from the Conventional Commit messages since the last tag, edited before publishing, and are kept in `CHANGELOG.md`.

To release version `1.2.0`:

1. Run the `release` workflow by hand on `dev`. Its summary has a draft of the notes: the `feat`, `fix` and `perf` commits since the last tag.
2. Edit the draft and add it to `CHANGELOG.md` under the heading `## 1.2.0`, in the PR that merges `dev` into `main`.
3. Tag the merge commit `v1.2.0` and push the tag. The `release` workflow checks that the commit is on `main`, builds both loaders with version `1.2.0`, and publishes each jar with the notes under `## 1.2.0`. It fails if that section is missing.

The workflow reads the project ids from the repository variables `MODRINTH_PROJECT_ID` and `CURSEFORGE_PROJECT_ID`, and the tokens from the secrets `MODRINTH_TOKEN` and `CURSEFORGE_TOKEN` of the `release` environment.

## Milestones

| # | Milestone |
|---|---|
| 0 | Spikes; see below |
| 1 | Format, loader, quest-only reload, sync, progress and teams with `TeamProvider`, generic tasks and rewards, quest screen with the default theme |
| 2 | Web editor (hosted), `editor-data` export |
| 3 | In-game editor at the Stable 1.0 scope in [EDITORS.md](EDITORS.md#two-editors) |
| 4 | Recipe viewers, guide books, Ponder, team mods, KubeJS events, stages, conditions, FTB Quests importer |
| | **Stable 1.0** |

From milestone 1 on, experimental features from [FEATURES.md](FEATURES.md) and the Economy addon are built on `dev` alongside. Dedicated integrations follow the tiers in [COMPAT.md](COMPAT.md#integrations).

### Milestone 0 spikes

Each spike ends in a short written result in the relevant doc, kept or rewritten.

- [Criterion tasks](COMPAT.md#proving-it), with GameTest players that own `PlayerAdvancements` on both loaders.
- Recheck every vanilla trigger name in [FORMAT.md](FORMAT.md#generic-tasks) against 1.21.1, and whether `recipe_crafted` reports the crafted amount.
- Redo the [26.x comparison](DESIGN.md#moving-to-26x) against the 1.21.1 jar.
- Registering `config/customquesting/pack/` as an always-on datapack and resource pack on both loaders.
- The quest-only reload over a datapack load.
- UI toolkit text editing and scrolling on both loaders.
- A local WebSocket server in the game client; see [EDITORS.md](EDITORS.md#security).
- Text wrapping parity between Java and TypeScript from exported glyph widths.
- Permission nodes on both loaders.
- The scale fixture, the benchmarks, and a first measurement of every [budget](DESIGN.md#budgets).
