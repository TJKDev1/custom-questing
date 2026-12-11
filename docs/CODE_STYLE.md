# Code style

These rules are mandatory. Most are enforced by a tool, and CI fails on any violation. Where a tool can't check a rule, the reviewer does; "the tool didn't catch it" is not an argument.

To break a rule, suppress it at the narrowest scope possible with a comment that says why. A suppression without a reason fails review. The `suppressions` check counts them in Java, TypeScript and Markdown: each name in `@SuppressWarnings`, `@NullUnmarked`, Checkstyle and Spotless comments that turn checks off, `biome-ignore`, `@ts-ignore`, `@ts-expect-error` and `@ts-nocheck`, and Vale comments that turn rules off. A PR that raises the count needs the `allow-suppression` label, which only the owner can apply. Like `owner-approved`, it approves one commit. The check compares totals against `dev` as it stands when the check runs, so it catches a rising count but not a PR that swaps one suppressed name for another. Changes to the files listed in `.github/CODEOWNERS` (lint configs, checks, Gradle files, ArchUnit tests, benchmark budgets, fixtures, `CLAUDE.md`) need the owner's `owner-approved` label; see [CONTRIBUTING.md](../CONTRIBUTING.md#workflow).

## Checking an API

Never write code against a Minecraft, loader or mod API from memory. Every dependency's version is pinned in `gradle/libs.versions.toml`, and Gradle downloads its sources. Read the sources for that version before using an API, and name the class you checked in the PR when the API is new to the codebase.

## General

**Write the smallest change that solves the problem.** No speculative parameters, extension points, or config options. Add the abstraction when the second caller arrives, not before.

**Delete, don't disable.** No commented-out code, no `if (false)`, no unused methods kept "in case". Git remembers.

**One way to do each thing.** If the codebase already has a helper for it, use that helper. If yours is better, replace the old one everywhere in the same PR.

**Fail loudly at boundaries, trust data inside.** Validate where data enters: file loading, network packets, commands, the public API. Past that point, code assumes the data is valid and doesn't re-check it.

**No dead branches for impossible cases.** If a state can't happen, throw `IllegalStateException` with a message saying which invariant broke. Don't return a fallback that hides the bug.

## Java

### Formatting

palantir-java-format via Spotless. Run `./gradlew spotlessApply`. Don't format by hand and don't argue about formatting in review.

### Static analysis

These fail on any violation. Vale runs in CI, in the `vale` job of `.github/workflows/docs.yml`. The others run in every `./gradlew build`:

| Tool | Checks |
|---|---|
| Error Prone | Common bug patterns; all warnings are errors |
| NullAway | Null safety; `@NullMarked` on every package |
| Checkstyle | Rules in this file the tools above don't cover: banned class suffixes, Javadoc outside `..api..`, `TODO` without an issue number, banner comments |
| ArchUnit | Module and package boundaries, below. Runs in every Gradle module except `errorprone-checks`, which holds only a compiler plugin and no mod code |
| Vale | The [DOCS_STYLE](DOCS_STYLE.md) word rules, applied to Java and TypeScript comments |

### Nullness

Every package has `package-info.java` with `@NullMarked` (JSpecify). Anything that can be null is annotated `@Nullable`. Prefer `Optional` for return values that may be absent; never use `Optional` for fields or parameters.

### Boundaries

Enforced by ArchUnit tests in every module except `errorprone-checks`:

- `common` imports only Java, vanilla Minecraft, DFU, JSpecify, JetBrains annotations, fastutil and SLF4J. Never a loader, never a compat mod. The exception is `..mixin..` in `common`, which may also import Mixin and MixinExtras. A mixin that both loaders need and that targets only vanilla classes lives there, once, and both loaders apply it from `customquesting-common.mixins.json`. A mixin that only one loader needs, or that uses a loader's API, stays in that loader's module.
- `..api..` imports only `..api..` and the same list.
- `common` never imports `common-exp`. Experimental code may import stable code. See [RELEASES.md](RELEASES.md#stable-and-experimental-features).
- Only classes in `compat/<modid>/` reference `<modid>`'s packages. The core reaches a compat module only by loading its descriptor class by name, after checking the mod is present; no other class names it. That makes "only after the guard" structural instead of a rule to remember. `BoundaryRules.MOD_PACKAGES` lists each module's mod and its packages, and every module's ArchUnit test checks them. fabric-permissions-api, a `compat/<modid>/` package inside the Fabric module, has a rule of its own in `BoundaryRules`.
- Client-only classes live under `..client..`, including mixins on client classes. Nothing outside `..client..` imports them or the client packages of Minecraft, NeoForge and Fabric API that `BoundaryRules` lists, so dedicated servers never load them.

### Naming

- Classes are nouns that say what the thing is: `QuestLoader`, `ItemTask`. Not `QuestManager`, `QuestHelper`, `QuestUtils`, `QuestHandler`, or `QuestService`; those names hide what the class does. Checkstyle rejects these suffixes.
- Methods are verbs: `load`, `complete`, `findById`. Boolean methods read as questions: `isComplete`, `hasDependencies`.
- No abbreviations except `id`, `nbt`, `gui`, `hud`, `ui`, `url`, and names Minecraft itself uses.
- No Hungarian notation, no `m` prefixes, no `I` prefix on interfaces, no `Impl` suffix. If an interface has one implementation, delete the interface, unless it's a boundary: platform services, `QuestCanvas`, and types in `..api..`.

### Types

- Records for data. Quest model classes are immutable records with a `CODEC`.
- `sealed` interfaces for closed sets, with `switch` pattern matching. No `instanceof` chains.
- `var` only when the type is written on the same line, as in `var quests = new ArrayList<Quest>()`.
- No raw types. No `Object` parameters to save writing a type.
- No checked exceptions in the API. Wrap them where they occur.

### Minecraft specifics

- Serialize with `Codec` and `StreamCodec`. Never hand-write JSON or `FriendlyByteBuf` reads and writes for something a codec can describe.
- Register through the loader's deferred or static registration, from `common` via the platform interface.
- Mixins are a last resort. Each mixin has a comment naming the event or API we looked for first and why it didn't work. Prefer `@Inject` and `@ModifyExpressionValue` (MixinExtras) over `@Redirect` and `@Overwrite`; `@Overwrite` is banned.
- Every network payload is checked on the receiving side: the sender has permission, the referenced quest exists, the player can see it. Clients are untrusted.
- Never touch the level or players from the network thread; enqueue onto the main thread.

### Porting

We move to 26.x later and drop 1.21.1; see [DESIGN.md](DESIGN.md#moving-to-26x). These rules keep that port small.

- **Mojang mappings in every module.** The Fabric module uses Loom's official Mojang mappings, never Yarn. 26.x ships under Mojang's names, so code written this way needs no renaming beyond Mojang's own.
- **One drawing layer.** Only classes in `..client.render..` import `GuiGraphics`. The quest screen, theme renderer and HUD draw through our `QuestCanvas` interface: nine-slice, sprite, text, item, line, scissor. ArchUnit enforces it. The port rewrites that one implementation.
- **No wrappers for renamed types.** Use `ResourceLocation` and other vanilla types directly. A rename costs one find and replace during the port; a wrapper costs every reader, forever. The drawing layer is the exception because its behavior changed as well as its name.

### Comments

A comment says why, not what. If code needs a comment to explain what it does, rename things or split the method first.

Write a comment for:

- A constraint the code can't express, such as "Ordering matters: tags must be bound before this runs."
- A workaround, with a link to the bug or upstream issue.
- A number whose origin isn't obvious.

Don't write:

- Comments restating the code (`// increment counter`).
- Javadoc that repeats the signature (`@param quest the quest`). Javadoc is required on the public API in `..api..` and nowhere else, and each piece must add something the signature doesn't say.
- Section banners (`// ===== Getters =====`), change logs, author tags, or `TODO` without an issue number. Use `TODO(#123): ...`.

### Performance

Books reach 10,000 quests; see [DESIGN.md](DESIGN.md#scale).

- Nothing iterates the whole book, all chapters, or all teams per tick, per event, or per packet. Use the indexes.
- Work per event is bounded by the team's frontier, not by book size.
- **Hot paths allocate nothing:** per-tick, per-event, per-frame and per-packet code. Mark each such method `@HotPath`. An Error Prone check bans streams, capturing lambdas, boxing, varargs and string building inside it, and fails the build if no JMH benchmark covers it. Reuse buffers. The one exception is the KubeJS listener; see [DESIGN.md](DESIGN.md#budgets).
- `HotPathCheck` in `errorprone-checks/` is that check. A benchmark covers a method when a `@Benchmark` method in `common/src/benchmarks/java` carries `@Covers("io.github.tjkdev1.customquesting.task.CriterionTaskTracker#award")`, naming the class and method. The check skips code inside a `throw` statement, which runs only after an invariant broke.
- Collections of ids use primitive-keyed maps from fastutil, which Minecraft already ships. Never `Map<Integer, ...>` on a hot path.
- Anything derived from the book is computed once on load and cached: layouts, dependency edges, search tokens, text layout. Caches are invalidated by reload, not by time.
- Work that can wait waits. Progress sync is batched to once per tick per player. Quest file writes and backups run off the main thread; progress saves go through vanilla's `SavedData`.
- Network packets carry ids and deltas, never whole objects the client already has.
- A change that touches a hot path runs the benchmarks and states the before and after numbers in the PR. See [DESIGN.md](DESIGN.md#measuring).

### Logging

SLF4J, one logger per class. `error` means a person has to act. `warn` means something was skipped and the pack author should know. `info` is limited to one summary line per load ("Loaded 214 quests in 12 chapters in 38 ms"). Never log in a per-tick path.

### Tests

- Pure logic (parsing, dependency resolution, layout, migrations) has JUnit tests in `common`.
- Behavior that needs a world (task completion, rewards, sync) has GameTests that run on both loaders.
- Format changes come with fixtures in `format/fixtures/`, which the editor tests read too.
- Test names describe behavior: `hiddenQuestIsNotSentBeforeDependenciesComplete`, not `testHidden2`.
- No mocking. Mockito and similar libraries are banned at the dependency level. If something is hard to test without mocks, split the logic out of the Minecraft-facing class.
- PIT mutation testing runs on `common` and fails the build below a mutation score of 80%, so tests that assert nothing don't pass.
- Every compat module has GameTests that run with its mod installed and without it.
- Error Prone's unused-code checks fail the build on unused methods, fields and parameters.

### API

Everything public in `..api..`, meaning `io.github.tjkdev1.customquesting.api` and its subpackages, is the API that addons build on. Public classes elsewhere are internal, even though Java lets addons reach them.

- **Frozen or experimental.** Frozen parts don't break within a major version; see [DESIGN.md](DESIGN.md#api). Everything else carries `@ApiStatus.Experimental` from JetBrains annotations, a compile-only dependency.
- **No speculative API.** An API type merges only with a user in the same PR or an open PR: the core, an official addon, or an integration.
- **Interfaces and records only.** No internal class appears in an API signature. Collections returned by the API are unmodifiable.
- **Breaking a frozen part** needs a major version. Before removal, the old member is marked `@Deprecated(forRemoval = true, since = "x.y")` for at least one minor release, with Javadoc naming the replacement.
- **CI checks binary compatibility** of frozen packages against the last release with japicmp, and fails on any break outside a major version.

### Dependencies

- Versions live only in `gradle/libs.versions.toml` and the editor's `package.json`. Dependabot proposes updates to the editor's dependencies and to every version a library or plugin entry in the catalog refers to, except the ones tied to Minecraft 1.21.1.
- **Licenses.** Code we ship, inside our jar or as a required dependency, must be under MIT, Apache-2.0, BSD, MPL-2.0 or LGPL. Compiling against another mod's API without shipping it is allowed whatever that mod's license is, which is how integrations work.
- **Runtime dependencies.** Players install Custom Questing, the loader, and on Fabric, Fabric API, the Fabric loader's own API. Nothing else: a small library we need is shipped inside our jar. A new required dependency needs the owner's approval.
- **A PR that adds a dependency** states what it's for, why existing code or Minecraft's own libraries can't do it, its license and its size.

### Player-facing text

- No player-facing string in code. Every one is a translation key in `assets/customquesting/lang/en_us.json`.
- Keys follow `customquesting.<area>.<name>`, lowercase with dots and underscores. Areas: `screen`, `editor`, `command`, `message`, `tooltip`, `config`, `error`.
- Messages say what happened and what to do next, and name the file or quest id: "Skipped quest examplepack:start/iron: field `title` is missing." No exclamation marks, no blame, no jokes.
- Text in the UI is sentence case. Buttons are verbs: **Claim**, **Pin**, **Open in editor**.

## TypeScript (editor)

- `strict: true`, plus `noUncheckedIndexedAccess` and `exactOptionalPropertyTypes`.
- Biome for formatting and linting, with its recommended rules as errors. knip fails the build on unused files, exports and dependencies.
- No `any`. No `as` casts except on values that one module has validated against the schema.
- Types for the quest format are generated from `format/schema/`, never written by hand.
- The general rules and the naming and comment rules above apply here too.

## Commits and PRs

- Conventional Commits: `feat(editor): drag to connect dependencies`. Scopes are the top-level folders. commitlint checks every commit in a PR, and Vale checks commit messages and the PR description.
- One logical change per PR. Refactors go in their own PR, before the feature that needs them.
- A PR that changes behavior changes or adds a test. A PR that changes the format changes the schema, the fixtures, and both implementations.
- The PR description says what changed and why, and how it was tested. Don't summarize the diff file by file; reviewers can read it.
