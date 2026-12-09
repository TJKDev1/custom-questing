# Contributing

Read [docs/CODE_STYLE.md](docs/CODE_STYLE.md) and [docs/DOCS_STYLE.md](docs/DOCS_STYLE.md) before your first PR. Reviews enforce both, and CI fails on anything the tools catch.

Questions go in [Discussions](https://github.com/TJKDev1/custom-questing/discussions). Issues are for bugs, features and integration requests, each through its form.

## Workflow

1. Work starts from an issue in a milestone. Issues labeled `agent-ready` have acceptance criteria and fit in one PR.
2. Branch from `dev`: `feat/<issue>-<short-name>`, `fix/<issue>-<short-name>`, `spike/<issue>-<short-name>`, or `docs/<issue>-<short-name>`.
3. Open the PR against `dev`. Its title is a Conventional Commit, because PRs are squash-merged and the title becomes the commit: `feat(editor): drag to connect dependencies (#42)`.
4. Keep a PR under about 400 changed lines, not counting generated files and fixtures. Split larger work into PRs that each leave `dev` working.
5. Fill in the checklist in the PR template, then run `python -I scripts/review_pr.py <number>` and turn on auto-merge: `gh pr merge <number> --squash --auto`.

Nobody reviews PRs by hand. A PR merges by itself when every required check passes, including `review`. That status comes from `scripts/review_pr.py`, which runs on the owner's machine: a separate Claude session reviews the PR's head commit against these docs and posts its findings as a comment. It runs from a checkout of the base branch, can only read files, and loads no instructions or settings from the PR. The status belongs to one commit, so every push needs a new review, and a commit isn't reviewed again unless the PR's title, description, base, linked issues or the owner's comments on those issues change. Until the first release brings the guardrails workflow to `main`, nothing resets the review status on PRs into `main`, so run the review on those by hand. Keep one open PR per commit: a PR whose head commit is also another open PR's head fails review until one of them is closed and the review runs again. If the review fails, fix the findings, push, and run it again. `python -I scripts/review_pr.py --pending` reviews every open PR that has no verdict yet, Dependabot's included. PRs from forks are left to the owner. If a check lets bad work through, the fix is a stronger check or rule, not a human review step.

**Guardrail files** are the ones listed in `.github/CODEOWNERS`: lint and CI configs, the checks themselves, the Gradle build scripts, wrapper and version catalog, budgets, fixtures, the style guides and `CLAUDE.md`. A PR that changes one fails the `guardrails` check until the owner approves its head commit by adding the `owner-approved` label. The approval belongs to that commit: after new commits, the label is removed and the owner adds it again. Removing the label revokes the approval. There are no exemptions. Dependabot's updates come as one grouped PR a month each for the actions, Gradle and the editor. The actions and Gradle PRs change guardrail files, so they need the label too. Agents never add that label. Keep guardrail changes in their own PR so the rest of the work isn't held up.

**When `dev` breaks.** PRs don't have to include the latest `dev` before they merge, so two PRs that pass alone can break `dev` together. If the build of a push to `dev` fails, the `build` workflow opens an issue titled "Build fails on dev", labeled `agent-ready`, with a link to the failed run. If that issue is already open, it adds a comment instead. Fixing it comes before any other issue, and any agent can take it. Until the build passes again, the required `dev-build` status fails on every PR into `dev` except one that links the issue with `Closes #<number>`, so only the fix merges. When a build of `dev` passes, the workflow closes the issue and sets `dev-build` to success on every open PR into `dev`. Don't close the issue by hand: while it's open, it is what holds the other PRs.

A workflow on any branch of this repository can also set the `review`, `owner-approval` and `suppression-approval` statuses, because a workflow's token can write commit statuses. Pushing such a branch needs push access. Only the owner has it, and agents push with the owner's credentials. Push access can set those statuses through the API directly, so a branch workflow gives nobody a new way around the checks.

PRs into `dev` are squash-merged. `main` only receives merge commits: from `dev` at release time, and fixes for released versions. See [docs/RELEASES.md](docs/RELEASES.md#branches).

## Definition of done

A PR is done when all of these hold:

- It does what its issue's acceptance criteria say, and no more.
- Behavior changes come with tests: JUnit for logic in `common`, GameTests for anything that needs a world, on every loader the feature supports.
- Experimental features are in `common-exp/` and on the experimental track in [docs/FEATURES.md](docs/FEATURES.md).
- A format change updates the schema, the fixtures, the mod and the web editor together.
- A changed decision updates the doc that records it.
- Hot-path changes state benchmark numbers before and after.
- New dependencies are justified as in [CODE_STYLE.md](docs/CODE_STYLE.md#dependencies).
- APIs from Minecraft, loaders or mods were checked against the pinned sources, and the PR names the classes checked when they're new to the codebase.
- All checks pass.

## Before you open a PR

```sh
vale sync                                        # once: the Java and TypeScript grammars for code comments
vale docs/ README.md CONTRIBUTING.md CLAUDE.md common common-exp neoforge fabric compat errorprone-checks editor   # word rules, code comments too
python scripts/check_docs.py                     # structure and links
./gradlew spotlessApply                          # formats Java
./gradlew build                                  # compiles, checks, tests and runs the GameTests on both loaders
```

Gradle needs JDK 25 to run, because Fabric Loom requires it. The mod compiles and runs on a JDK 21 toolchain, so install both. Gradle finds an installed JDK 21 by itself. If it doesn't, see [toolchain detection](https://docs.gradle.org/current/userguide/toolchains.html#sec:auto_detection).

For changes in `editor/` or `format/`, also run these in `editor/`, with Node 26 and pnpm:

```sh
pnpm install
pnpm check                                       # tsc, Biome, knip and the tests
pnpm build                                       # production build in dist/
```

`pnpm check` runs `biome ci`, so run `pnpm exec biome check --write .` first to fix formatting.

CI also checks your PR title and commit messages.

### Checks, tests and benchmarks

`./gradlew build` runs every task in this table except `spotlessApply`, `jmh`, `jmhAllocations`, `scaleFixture` and `scaleMemory`. A task without a module prefix runs in every module. Each source set has its own compile and Checkstyle task: `main` and `test` in every module, `testFixtures` and `benchmarks` in `common`, `gametest` in `common`, the loaders, `compat/ftbteams`, `compat/openpartiesandclaims` and `compat/argonauts`, and `gametestWithFtbTeams`, `gametestWithOpenPartiesAndClaims` and `gametestWithArgonauts` in `neoforge` and `gametestWithArgonauts` in `fabric`, which hold no code and give a run with a team mod its own classpath.

| Task | Runs | Fails when |
|---|---|---|
| `spotlessApply` | palantir-java-format on the Java files of every source set | Never. It rewrites the files |
| `spotlessCheck` | The same formatter, without writing | A file isn't formatted. Run `spotlessApply` |
| `compileJava`, `compileTestJava`, `compileTestFixturesJava`, `compileGametestJava`, `compileBenchmarksJava` | javac with Error Prone and NullAway. The code JMH generates for the benchmarks is left out of both | Error Prone reports anything, because warnings are errors. NullAway finds a possible null dereference, or a package without `@NullMarked` |
| `checkstyleMain`, `checkstyleTest`, `checkstyleTestFixtures`, `checkstyleGametest`, `checkstyleBenchmarks` | Checkstyle with `config/checkstyle/checkstyle.xml` | A class name ends in a banned suffix, Javadoc is outside `..api..`, a `TODO` has no issue number, or a comment is a banner |
| `test` | ArchUnit on the classes of every source set in the module, except in `errorprone-checks`: nothing outside `..client.render..` uses `GuiGraphics`, and nothing outside `..client..` uses our client classes or the client packages of Minecraft and the loaders, nothing outside `compat.<modid>` uses a mod listed in `BoundaryRules.MOD_PACKAGES`, nothing outside a `..compat.<modid>..` package names a class in one, and only `..compat.fabricpermissionsapi..` uses fabric-permissions-api. ArchUnit on the module's main classes: our `..api..` uses only `..api..` and the libraries in [CODE_STYLE.md](docs/CODE_STYLE.md#boundaries). In `errorprone-checks`, the `HotPathCheckTest` tests. In `common`, also the JUnit tests in `common/src/test`, and ArchUnit on `common`'s main classes: they use only `common` and those libraries. In each `compat/<modid>/` module, also a test that the mod id has a row in `docs/COMPAT.md` | A test fails |
| `:common:pitest` | PIT mutation testing on `common`, without the ArchUnit tests. The report is in `common/build/reports/pitest/` | Fewer than 80% of mutants are killed, or PIT finds nothing to mutate |
| `:neoforge:runGameTest` | NeoForge GameTest server with the tests in `neoforge/src/gametest` and the shared ones in `common/src/gametest` | A required GameTest fails |
| `:fabric:runGameTest` | Fabric API GameTest server with the tests in `fabric/src/gametest` and the shared ones in `common/src/gametest` | A required GameTest fails |
| `:fabric:runGameTestWithoutPermissionsApi` | The same GameTests with fabric-permissions-api disabled through `-Dfabric.debug.disableModIds` | A required GameTest fails |
| `:neoforge:runGameTestWithFtbTeams`, `:fabric:runGameTestWithFtbTeams` | The same GameTests with FTB Teams installed, plus the ones in `compat/ftbteams/src/gametest`. The other GameTest runs have no FTB Teams; on Fabric they disable it through `-Dfabric.debug.disableModIds` | A required GameTest fails |
| `:neoforge:runGameTestWithOpenPartiesAndClaims`, `:fabric:runGameTestWithOpenPartiesAndClaims` | The same GameTests with Open Parties and Claims installed, plus the ones in `compat/openpartiesandclaims/src/gametest`. The other runs have no Open Parties and Claims, and disable it on Fabric the same way | A required GameTest fails |
| `:neoforge:runGameTestWithArgonauts`, `:fabric:runGameTestWithArgonauts` | The same GameTests with Odyssey Allies, formerly Argonauts, installed, plus the ones in `compat/argonauts/src/gametest`. The other runs have no Argonauts on their classpath, on Fabric too, because Open Parties and Claims loads its own Argonauts support whenever Argonauts' classes are present | A required GameTest fails |
| `:common:jmh` | JMH benchmarks in `common/src/benchmarks`, with the GC profiler | Never. Read time per operation from `ns/op` and allocations per operation from `gc.alloc.rate.norm` |
| `:common:jmhAllocations` | The same benchmarks except `ScaleBenchmark` and `ReloadBenchmark`, in one fork with three 500 ms iterations, writing `common/build/jmh/allocations.json`. Its times mean nothing | Never. `scripts/check_allocations.py` judges the output, below |
| `:common:scaleFixture` | Writes `format/fixtures/scale/`, or the folder `-PscaleFixture=<folder>` names, from a fixed seed. It deletes the folder first, and fails instead if the folder has files but no scale fixture `pack.mcmeta` | Never. The nightly `benchmarks` workflow fails if the committed fixture differs from its output |
| `:common:scaleMemory` | Loads the scale fixture twice and prints the heap the second load holds, measured after full collections | The heap held is above the 64 MB budget in [DESIGN.md](docs/DESIGN.md#budgets) |

The `benchmarks` workflow runs `:common:jmh` every night on GitHub's runner and keeps the JSON results as an artifact of the run, which GitHub deletes after 90 days. It never runs on pull requests. Its `report` job runs `scripts/check_benchmarks.py`, which lists any findings in the run's summary. On a scheduled run, it opens the "Nightly benchmarks are over budget or slower" issue, or comments on it, when a benchmark is above its budget in [DESIGN.md](docs/DESIGN.md#budgets), or when each of the last 3 nights is more than 10% slower than the median of the 7 nights before them, or of at least 3 if there are fewer. The script holds the budgets JMH measures, so a budget change in DESIGN.md needs the same change there. `:common:jmh` takes JMH options through `--args`. For example, `./gradlew :common:jmh --args="PlatformBenchmark -f 1"` runs one benchmark class in one fork. `--args` replaces the default `-prof gc`, so add it back if you need allocations.

The build fails if Mockito, EasyMock, PowerMock, JMockit, MockK or jMock is a dependency of any configuration, declared or transitive. See [CODE_STYLE.md](docs/CODE_STYLE.md#tests).

### Allocation check

The `allocations` CI job runs `./gradlew :common:jmhAllocations`, then `python -I scripts/check_allocations.py common/src/benchmarks/allocations.json common/build/jmh/allocations.json`. The job then runs `./gradlew :common:scaleMemory`. The script fails when a benchmark allocates more than 0.1 bytes per operation above its entry in `allocations.json`, when a benchmark has no entry, or when an entry has no benchmark. Run both commands after changing a hot path. `allocations.json` is a guardrail file, so adding, lowering or raising an entry needs the owner's approval. Lower an entry when your change removes allocations. Raise one only with the reason in the PR description.

The check runs every benchmark in `common/src/benchmarks` except `CriterionTaskBenchmark.dispatch`, `ScaleBenchmark` and `ReloadBenchmark`. The last two load the 10,000-quest scale fixture and allocate more whenever the format grows. Every entry is 0 except `QuestMapBenchmark.frame view=768`, including `CriterionTaskTracker.award` through `awardTask` and `awardVanillaAdvancement`, and `CraftTaskTracker.craft` through `CraftTaskBenchmark.craft`. In six runs on Windows and three on GitHub's runner, `loaderName` and the `award` entries measured at most 0.0006 bytes per operation: JMH's own allocations, spread over the operations of an iteration. In nine runs on Windows, `craft` measured at most 0.0157 bytes per operation, at 100 tasks, where an iteration runs the fewest operations. `dispatch` is left out because the vanilla loop it copies allocated 0 or 40 B per event at the same listener count in different runs. `frame view=768` draws 1,024 quests, about 40 µs per frame on Windows, so an iteration runs few frames. It measured 0.6 to 0.77 bytes per frame at the check's 500 ms iterations and 0.05 at 5 s iterations: JMH's own allocations, about 7 KB per iteration. Its entry is 3, to leave room for GitHub's slower runner. `frame view=96` runs the same code on 16 quests and measured 0.015 bytes per frame, so its entry of 0 catches a single object allocated per frame.

The check covers only allocations among the counts in [DESIGN.md](docs/DESIGN.md#measuring). JUnit tests check the others. `ScrollListTest` pins exact draw calls, `CriterionTaskTrackerTest` exact listeners registered, and `QuestStatesTest` exact index nodes visited. `BookSyncTest` holds the bytes of the join manifest under the 20 KB budget, and `QuestIndexTest` bounds the visits of a build to between 1 and 4 times the number of quests plus edges. `:common:scaleMemory` checks the memory held by the scale fixture. JMH's auxiliary counters can't hold such counts, because they report a total per iteration, which depends on how many operations ran.

### Running the game

If your change affects startup, check that the mod still loads on each loader: `./gradlew :neoforge:runClient`, `:neoforge:runServer`, `:fabric:runClient` and `:fabric:runServer`. The dedicated server stops at first start until you set `eula=true` in `<loader>/run/server/eula.txt`.

Dev runs use Mojang names and load the mod from build output. CI also starts each built jar in a clean production server, with intermediary names and Fabric API on Fabric. A client without the mod and one with another protocol are refused, a test player joins, and the script checks that every server mixin applied, the pack folder loads, and `/customquesting reload` reports the chapter of the changed quest file in the translated message. A mixin whose target class the run never loads fails the check, so a new mixin may need a step in the scenario. With `openpartiesandclaims` as a fifth argument, the server also has Open Parties and Claims, and the check requires the party mixin and that creating a party moves the player's team. To run it locally with JDK 21, give it an empty folder: `python -I scripts/check_production_server.py fabric fabric/build/libs/<jar> <folder> <path to java>`.

## What reviewers reject

- Code or docs that break a rule in the style guides, without a suppression and a reason.
- A PR that doesn't meet the definition of done.
- More than one logical change in a PR.

## Security

Report vulnerabilities privately; see [SECURITY.md](SECURITY.md). Never in a public issue.
