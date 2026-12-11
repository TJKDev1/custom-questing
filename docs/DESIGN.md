# Design

Status: draft. [Milestone 0](RELEASES.md#milestone-0-spikes) is in progress on `dev`, and nothing is released yet. This file records decisions and the reason for each. A PR that changes a decision updates this file in the same PR.

| File | Covers |
|---|---|
| [FORMAT.md](FORMAT.md) | Quest file format, data model, tasks, rewards and quest text |
| [FEATURES.md](FEATURES.md) | Every feature and its track |
| [EDITORS.md](EDITORS.md) | Web and in-game editors, live sync, permissions, security |
| [RELEASES.md](RELEASES.md) | Experimental features, branches, versions, publishing, milestones |
| [COMPAT.md](COMPAT.md) | Mod integrations and the abstractions behind them |

Custom Questing is licensed under LGPL-3.0 (`COPYING.LESSER`, with the GPL text in `COPYING`). Addons and packs that use the API can use any license.

## Goals

1. A pack author can build a complete quest book without launching the game, and see it the way players will.
2. Any item shown in a quest opens its recipes, uses, or Ponder scene in one click, with whichever recipe viewer is installed.
3. The default book looks good with no configuration. Every visual can be replaced by a resource pack.
4. Quest files are plain text that diff and merge cleanly in git.
5. A book of 10,000 quests is as smooth to play and edit as a book of 100.
6. Pack authors are the main users, but nothing is locked to them. Server admins and, with permission, players can author books, and addons can extend every part of the mod, editors included.

Not planned: a scripting language of our own (KubeJS covers scripting), legacy Forge, Quilt-specific support, and any Minecraft version other than the current one: 1.21.1 now, 26.x after the move.

## Platform

NeoForge and Fabric, Java 21, Minecraft 1.21.1.

The users are pack authors, so the version is the one content packs use. Modrinth search on 2026-12-09 listed 5,377 modpacks for 1.21.1, between 1,167 and 1,739 for each of 26.1.2, 26.2 and 26.3, and 36 for 26.4, released the day before. The most-downloaded 26.x packs are performance and vanilla-plus packs, which rarely ship quests. The big content packs, including the two largest Cobblemon packs, are on 1.21.1. Create, Cobblemon, EMI and Mekanism had no 26.x build.

1.20.1 lists 7,429 packs but runs on legacy Forge and pre-component item NBT. Supporting it would mean a third loader and a second item format.

```
common/        game logic, API and shared vanilla mixins; vanilla, DFU, JSpecify, JetBrains annotations, fastutil and SLF4J only, plus Mixin and MixinExtras in ..mixin..
common-exp/    experimental features; see RELEASES.md
neoforge/      ModDevGradle; event wiring
fabric/        Fabric Loom; event wiring
errorprone-checks/  build-time Error Prone checks, such as HotPathCheck
compat/<mod>/  one subproject per integration; see Mod integrations
format/        JSON Schema and fixture packs: the contract between mod and editor
editor/        web editor (TypeScript)
docs/
```

The layout follows MultiLoader-Template. Loader-specific calls go through interfaces in `common/.../platform/`, resolved with `ServiceLoader`. Calls whose signatures name client classes, such as registering a key mapping, go through `ClientPlatform` in `platform/client/`, so a dedicated server never loads it. We don't use Architectury API: it would add a runtime dependency every player has to install, to save us writing a few interfaces. On Fabric the mod requires Fabric API, which nearly every Fabric pack has. Without it, a Fabric server prints our messages as translation keys, because only Fabric API loads mod lang files on the server.

Every dependency version is pinned in `gradle/libs.versions.toml`, and Gradle downloads sources for each. That catalog is the "pinned version" CODE_STYLE and CLAUDE.md refer to.

### Moving to 26.x

We build on 1.21.1 first and move to 26.x later. Once the 26.x version ships, 1.21.1 gets no further releases. Building forward is easier than backporting, and every mod we test against runs on 1.21.1 today.

Quest files carry over. A pack that moves to the 26.x version keeps its book without converting it, apart from ids of items Mojang or a mod renamed, and values whose Mojang codec changed. Those values sit in item filter `components` and `predicate`, and `criterion` task `conditions`. The [format migrations](FORMAT.md#versions) handle both. Our own [item filter](FORMAT.md#item-filters) keeps vanilla codec changes out of most files.

The table compares the 1.21.1 jar we build against (NeoForm `1.21.1-20240808.144430`) with the 26.1.2 jar. We compiled `common`'s main, test, GameTest and benchmark sources against 26.1.2 after the renames below, and every vanilla API in the compile errors has a row. The Fabric and NeoForge modules weren't compiled. Instead, `javap` checked every class and member their mixins target, including the ones now shared from `common`, and every vanilla method they override. Loader APIs aren't in the table.

| Area | Change in 26.1.2 | Port cost |
|---|---|---|
| Jar | No obfuscation, under Mojang's names. Class files are version 69 (Java 25); 1.21.1's are 65 (Java 21) | Toolchain bump. No renaming beyond Mojang's own, since every module uses Mojang mappings |
| Renames | `ResourceLocation` is `Identifier`. Package `advancements.critereon` is `advancements.criterion`. `net.minecraft.FileUtil` is `net.minecraft.util.FileUtil`. `DimensionTransition` is `TeleportTransition`, and `ServerPlayer.changeDimension` is `teleport`. `ClickType` is `ContainerInput`. `Cow`, `Wolf` and `Villager` moved into subpackages | Find and replace |
| Criterion hooks | Unchanged: `PlayerAdvancements.award`, `registerListeners(ServerAdvancementManager)` and the `player` field, `CriterionTrigger.addPlayerListener`, `removePlayerListener` and `Listener`, `Criterion`, the `Advancement` constructor and `AdvancementHolder` | None. The `PlayerAdvancements` mixin applies as written |
| Packs and reload | Unchanged: the `PackRepository` constructor and `sources` field, `RepositorySource`, the `Pack`, `Pack.Metadata`, `PackLocationInfo` and `PackSelectionConfig` constructors, `PathResourcesSupplier`, the `KnownPacksManager` constructor's call to `createVanillaTrustedRepository`, and `SimplePreparableReloadListener.prepare` and `apply`. `PreparableReloadListener.reload` takes a `SharedState`, an `Executor`, the `PreparationBarrier` and an `Executor`, instead of the barrier, a `ResourceManager`, two `ProfilerFiller`s and two `Executor`s | The Fabric mixins apply as written. The reload listeners `CustomQuestingFabric` and `CustomQuestingFabricClient` register with Fabric API override `reload`, so they change |
| Command permissions | `Commands.LEVEL_GAMEMASTERS` and the other levels are `PermissionCheck` objects, not `int`. `CommandSourceStack.hasPermission(int)` is gone, and `Commands.hasPermission(PermissionCheck)` builds the `requires` predicate | One line per command |
| Screen drawing | `Screen.render(GuiGraphics, ...)` is `extractRenderState(GuiGraphicsExtractor, ...)`. Drawing adds elements to a `GuiRenderState` instead of writing to a buffer source, and `flush` is gone. `drawString` is `text`, `renderItem` is `item`, `renderTooltip` is `setTooltipForNextFrame`, `blitSprite` takes a `RenderPipeline`, and `pose()` is a 2D `Matrix3x2fStack` instead of a `PoseStack`. `fill`, `enableScissor` and `disableScissor` keep their signatures | `GuiGraphicsCanvas`, `CanvasScreen` and the ArchUnit rule that names `GuiGraphics`, if the drawing rule in [CODE_STYLE.md](CODE_STYLE.md#porting) holds |
| Screen input | `mouseClicked`, `mouseReleased` and `mouseDragged` take a `MouseButtonEvent` instead of coordinates and a button. `keyPressed` takes a `KeyEvent`, and `charTyped` a `CharacterEvent`. `mouseScrolled` is unchanged. The `KeyMapping` constructor takes a `KeyMapping.Category`, made from an `Identifier`, instead of a category translation key | The input handlers of every screen, which the drawing rule doesn't cover. Today that's `UiTestScreen`, `UiTestKey`, `QuestBookScreen` and its `KEY` |
| `SavedData` | `ProgressStore` stores [progress](#progress-and-teams) in it. 1.21.1 saves through `SavedData.save(CompoundTag, HolderLookup.Provider)` and a `SavedData.Factory` keyed by a string, to `data/<name>.dat`. `ProgressStore` also overrides `SavedData.save(File, HolderLookup.Provider)` to copy the previous file to `.bak` before the write. 26.1.2 has no `save` method. A `SavedDataType(Identifier, Supplier, Codec, DataFixTypes)` encodes the data with its `Codec` to `data/<namespace>/<path>.dat`, and `MinecraftServer.getDataStorage()` adds a store per server next to each level's | Progress already gets a `Codec` under [CODE_STYLE.md](CODE_STYLE.md#minecraft-specifics). The load and save code changes, and existing progress files move to the new path. The `.bak` copy needs another place to run, since the `save(File, HolderLookup.Provider)` override goes too |
| Data components | 110 item component types, up from 57. `fire_resistant`, `hide_tooltip` and `hide_additional_tooltip` are gone, replaced by `damage_resistant` and `tooltip_display`. All 9 components with a `show_in_tooltip` field lose it: `attribute_modifiers`, `enchantments`, `stored_enchantments`, `can_place_on`, `can_break`, `dyed_color`, `trim`, `jukebox_playable` and `unbreakable`. `food` keeps only `nutrition`, `saturation` and `can_always_eat`. Values whose shape changed include an integer `custom_model_data` and a string `lock`. 26.1.2's `DataComponentPatch.CODEC` rejects a removed component, a changed shape, and `dyed_color` with `show_in_tooltip`. It accepts `food` with `eat_seconds` or `effects`, and `unbreakable` with `show_in_tooltip`, and drops those fields without an error | [Item filter](FORMAT.md#item-filters) `id` and `tag` carry over. A [format migration](FORMAT.md#versions) rewrites each changed `components` value, `predicate` and `criterion` task `conditions`. Without one, some fail to load and some lose a field silently |
| Tests | `@GameTest`, `@GameTestGenerator` and `TestFunction` are gone. A test is a `Consumer<GameTestHelper>` in `Registries.TEST_FUNCTION`, run by a `GameTestInstance` in `Registries.TEST_INSTANCE`. `GameTestAssertException` takes a `Component` and an `int`. `CriterionTriggerInstance.validate` takes a `ValidationContextSource` instead of a `CriterionValidator`. `ServerPlayer.server` is private, and `level().getServer()` reaches the server. `Entity.kill()` takes a `ServerLevel`, and `moveTo` is `snapTo`. `ServerboundInteractPacket` has no factory methods. `ConsumeItemTrigger.TriggerInstance.usedItem(ItemLike)` also takes a `HolderGetter<Item>`, and the `Inventory` constructor takes an `EntityEquipment`. `SoundEvent.getLocation()` is `location()`, and `ClientboundPlayerPositionPacket.getId()` is `id()` | Every GameTest class registers again, on both loaders. The rest is about one line per call, in tests and benchmarks |
| Libraries | DataFixerUpper 8.0.16 is 9.0.19, where `Codec.unit` is `MapCodec.unitCodec`. authlib 6.0.54 is 7.0.63, where `GameProfile.getId()` is `id()` | Find and replace |

**When to move:** when Create and Cobblemon both ship builds for a 26.x version. Re-check before Stable 1.0. We never maintain both versions at once.

Checked on 2026-12-09: neither ships a 26.x build, so we stay on 1.21.1. Create's newest Modrinth build is 6.0.10 for 1.21.1, from 2026-04-21, and Cobblemon's is 1.8.4 for 1.21.1, from 2026-10-27.

## Where quest data lives

Quest definitions are server data and load as datapack resources, under our own folder so other mods' data can't collide with them:

```
data/<namespace>/customquesting/book/<book>.json
data/<namespace>/customquesting/chapter/<chapter>.json
data/<namespace>/customquesting/quest/<chapter>/<quest>.json
```

Mods can ship chapters inside their jar, and packs can override or remove any shipped file with a higher-priority datapack. A chapter has an `order` key and can name the book it belongs to, so a mod's shipped chapter lands in a defined place in the pack's book.

The mod registers `config/customquesting/pack/` as an always-on datapack and resource pack. A pack author edits one folder that applies to every world, and lang files and images in it reach clients.

The pack's id is `customquesting/pack`, and the folder needs no `pack.mcmeta`. It's a required pack at the top of the list, and vanilla adds required packs back whenever it rebuilds a pack selection. A new world enables it, a world whose `level.dat` disables it enables it again, and the pack screens can't remove it. NeoForge adds it through `AddPackFindersEvent`. Fabric API for 1.21.1 adds packs only from inside a mod jar, so on Fabric a mixin adds it to every `PackRepository`.

The pack stays out of one repository: the vanilla-only one a client decodes a server's known packs with. Otherwise a client's own folder would override registry data the server didn't send. NeoForge skips it when `AddPackFindersEvent.isTrusted()` is true; on Fabric a client mixin on `KnownPacksManager` removes it.

Being required matters in two more cases:

- `/datapack disable customquesting/pack` reloads without the folder's files but leaves the pack selected, so the next `/reload` or restart loads them again. We keep vanilla's behavior: it's a quick way to test a world without the folder, and blocking it would need a mixin into `DataPackCommand` for no gain.
- `--safeMode` loads only vanilla data, plus required packs, so it still loads the folder. We keep this too: safe mode recovers a world from data that stops it loading. A broken quest file never does that; see [bad data](FORMAT.md#bad-data). Broken registry data in the folder, such as a worldgen file, can, and the fix is to edit or remove it in `config/customquesting/pack/`, outside the world.

Appearance is client data: `assets/<namespace>/customquesting/theme/<theme>.json` plus textures. A player can restyle the book with a resource pack without touching quest logic.

Clients never read quest files; see [Sync](#sync).

### Reloading

`/reload` reloads everything, but rebuilds recipes, tags and advancements too, which takes tens of seconds in large packs. Editing never waits for it.

Editors write to `config/customquesting/pack/` and call a quest-only reload. It re-reads changed files in that folder from disk, applies them to the in-memory index over the last datapack load, and sends players the affected chapters. Quests shipped by mods or other datapacks change only through `/reload`.

The quest-only reload lists the folder's `data/<namespace>/customquesting/` JSON files with their modification times and sizes. It re-reads the files that changed since the last datapack load or quest-only reload, and looks each one up in the packs of the last datapack load, top first. A higher pack still overrides the folder, a deleted file falls back to the copy in a lower pack, and a higher pack's `filter` in its `pack.mcmeta` hides the copies below it, so a following `/reload` gives the same result. If a file can't be read, for example while another program locks it, the loader records `invalid_value` with the read error and reads the file again at the next quest-only reload.

Some file systems store modification times in steps of up to 2 seconds, so a file rewritten within one step can keep its time and size. The listing keeps the content of each file modified within 2 seconds before it, and the next reload compares that content. Until milestone 1 brings the editors' call, `/customquesting reload` runs the quest-only reload for sources with the [`customquesting.edit`](EDITORS.md#permissions) permission.

| Files in the folder | Changed | Median time |
|---|---|---|
| 1 | 1 | 0.6 ms |
| 1,000 | 1 | 2.3 ms |
| 1,000 | 1,000 | 149 ms |

Measured on the [reference machine](#measuring), with the folder on a Samsung 990 PRO SSD, in a NeoForge GameTest server. Each number is the median of 10 runs after 3 warm-up runs, timing the reload alone, with quest files of about 200 bytes. The spike's index kept each file's text. The quest loader decodes each changed file and links the whole book again, which adds to these times.

The table predates the 2-second content check. That check reads a file modified within 2 seconds before a reload twice: once when listing it and once through its pack. An editor's write followed by a reload is that case. A JUnit run of the quest-only reload on the reference machine, with only the folder as a pack, measured the cost:

| Files in the folder | Changed | Without the check | With it |
|---|---|---|---|
| 1 | 1 | 0.9 ms | 1.8 ms |
| 1,000 | 1 | 3.0 ms | 5.7 ms |
| 1,000 | 1,000 | 301 ms | 642 ms |

## File format

Item filters, canonical form, format versions, bad data, the data model, generic tasks, rewards and quest text are in [FORMAT.md](FORMAT.md). A PR that changes the quest file format updates FORMAT.md in the same PR.

## Progress and teams

The server is the authority. Progress is stored per team in world `SavedData`, keyed by quest id and task id. Every player starts in a team of one. Team mods plug in through `TeamProvider`; see [COMPAT.md](COMPAT.md#abstractions).

Reward claims are recorded per player, not per team, so a claim follows the player across team changes.

| Case | Rule |
|---|---|
| More than one team mod is installed | One provides the teams: FTB Teams, then Open Parties and Claims, then Argonauts. The first one installed wins, and the server logs a warning naming the ones it ignores. The others' changes move no progress |
| A player creates a team | The new team starts with the player's progress, as if their team of one merged into it |
| A player joins a team | The player works on the team's progress. Their old progress stays with their old team |
| A player leaves a team | The player starts a team of one with a copy of the team's progress, replacing what their team of one had before they joined |
| Two teams merge | Completed quests and task counts are combined, taking the higher count. Distinct tasks combine the keys both teams counted |
| A player switches teams | Rewards they claimed stay claimed; rewards they never claimed can be claimed on the new team |
| A member is offline | Team progress still advances. Manual rewards wait for them; automatic rewards are given on their next login |
| The team mod is removed | On their next login, each player gets a team of one with a copy of their last team's progress. `ProgressStore` keeps each player's last team for this |
| A fake player acts (deployers, auto-crafters) | Ignored, unless the task sets `"automation": true`. Then it counts for the player whose UUID it has, and only while that player is online. Fabric API asks fake players to share their owner's UUID, and the machine mods that record who placed them do so on NeoForge too; see [FAKE_PLAYERS.md](FAKE_PLAYERS.md). A fake player with its mod's UUID or a random one has no known owner and counts for no one. The mod doesn't guess an owner from the machine's position or a player name |
| A spectator acts | Ignored |
| An admin resets a quest | The team loses its task counts and completion of the quest. Each current member loses their claims of its rewards, so completing it again gives them again: admins reset a quest to let a team redo it. Former members keep their claims |

When a pack updates its book, progress follows: `previous_ids` carries renames and moves, progress for removed quests is kept but unused, and a task whose definition changed keeps its count only if its type and filter are unchanged. A task's target, `count` or the `amount`, `levels` or `value` of fluid, energy, xp and stat tasks, isn't part of its filter. Progress migrates once the server has started, after each `/reload` and after each quest-only reload. The progress store loads with the overworld, after the first data pack load, so migration waits until then. Completing a quest drops its task counts, so a team keeps counts only for quests it hasn't completed.

Progress is saved through `SavedData`. A copy of the previous save is kept as `customquesting_progress.dat.bak`, and each save records the format version it was written with.

## Scale

Target: a book of 10,000 quests in 200 chapters plays and edits without visible stalls. `format/fixtures/scale/` holds a generated book of that size, written by `./gradlew :common:scaleFixture` from a fixed seed. Chapters hold 10 to 90 quests. Most quests depend on one to three of the few before them, some through `any` or `count`, and 3% on a quest in an earlier chapter. One description in ten runs to several sentences.

**Server.** The loaded book is an index by id with forward and reverse dependency edges. Nothing iterates the whole book per tick or per event. Each team has a frontier: the quests that are available and incomplete. Only frontier tasks listen for events; see [COMPAT.md](COMPAT.md#criterion-tasks).

**Load.** Quest files are parsed in parallel, then linked into the index on the main thread.

### Sync

On join, the server sends a manifest: the chapter list with a content hash per chapter. The client asks for a chapter when the player opens it. The server answers a player once per chapter for each manifest it sends them, so a client can't make it send the same chapter again and again.

A chapter is sent in two parts:

- **Public part:** every quest that has `visible` or `locked` visibility. It's the same for every player, so the client caches it on disk, keyed by server and hash. After a reload, only chapters whose hash changed are fetched again. The client names the server by the address it connected to, or by the folder of the world it hosts. The client picks the name, not the server, so a server can't point the client at another server's cache and learn from its requests what that cache holds.
- **Reveals:** `hidden` and `secret` quests the player's team can now see. Sent per team as they're revealed, never cached on disk.

Progress is sent per open chapter, plus changes to the frontier and pinned quests. Hidden and secret quests never reach a client that can't see them. The first time the player opens the book, the server sends the open chapter's progress and the team's whole frontier. After that it sends changes, batched once per tick per player. It sends both in full again after a reload, a team change, a team merge or a reset. It answers a client that switches chapters at most every 4 ticks, so a client can't make it send a chapter's progress every tick.

Search runs on the client, in the player's language. On the first search, the server sends an index of every quest the team can see: ids, title keys and the item ids in its tasks. The client resolves names from its own lang data.

The network protocol has its own version number. A client whose protocol differs from the server's is refused at join with a message naming both mod versions. A client without the mod is refused too, on both loaders, with a message naming the server's mod version: the book is the only way to see quests and claim manual rewards. Both checks run in the configuration phase. On NeoForge every payload is registered as optional, so NeoForge's own negotiation lets these clients through to our check, whose message names the mod versions.

### Client

Each chapter's nodes sit in a spatial index. The map draws only what's on screen, batches dependency lines, and caches text layout. Both editors load chapters on demand and draw long lists virtually.

On the quest map, one unit of a quest's `position` is 24 GUI pixels at zoom 1, the default theme's node size. Zoom runs from 0.25 to 4, and panning stops when the centre of the view reaches the edge of the chapter's quests. A dependency line is drawn when the client has both quests and at least one of them is on screen.

### Budgets

Performance is a feature of this mod, not a cleanup task. Budgets apply to the scale fixture. Timing budgets are measured on GitHub's standard Linux runner.

| Benchmark | Budget | Checked |
|---|---|---|
| Quest-only reload of the scale fixture | Under 1 s | Nightly |
| Server memory held by the loaded scale fixture | Under 64 MB | Every PR |
| Join sync | Under 20 KB sent | Every PR |
| Opening an uncached 100-quest chapter | Under 50 ms to first frame | Nightly |
| Opening a cached chapter | Under 10 ms to first frame | Nightly |
| Quest map with 1,000 nodes on screen | Under 2 ms of CPU per frame | Nightly |
| Server tick cost, 20 players working through the frontier | Under 0.25 ms | Nightly |
| Allocations in our code per event, from the point vanilla hands it to us | Zero | Every PR |
| Web editor opening the scale fixture | Under 1 s to an interactive map | Nightly |

Vanilla's own trigger dispatch allocates per event, so the allocation budget starts where our listener is called.

`ScaleBenchmark` times the two steps of a load, on one thread, for the whole scale fixture:

| Step | Time | Allocated |
|---|---|---|
| Decode every file from its text | 77 ms | 152 MB |
| Link the decoded quests into a `QuestIndex` | 6.8 ms | 4.2 MB |

Measured on the [reference machine](#measuring) with `./gradlew :common:jmh --args="ScaleBenchmark -prof gc -f 3"`: the mean of 3 forks of 5 two-second iterations, after 5 warm-up iterations. The task and reward types are stand-ins that read only the fields the fixture uses.

The first measurements of the two scale fixture budgets:

| Benchmark | Measured | Budget |
|---|---|---|
| Quest-only reload after one quest file changed | 203 ms, 13 MB allocated | Under 1 s |
| Server memory held by the loaded scale fixture | 18.5 MB | Under 64 MB |

- **Reload:** `ReloadBenchmark` lists the quest folder, decodes the changed file and links the whole book again. Measured on the reference machine with `./gradlew :common:jmh --args="ReloadBenchmark -prof gc -f 3"`, with the same iterations as above, while other builds kept every core busy. The error is ±49 ms.
- **Memory:** `./gradlew :common:scaleMemory` loads the fixture twice and takes the heap in use after full collections, before and after the second load. It fails above the budget, and the `allocations` job runs it on every PR. Three runs gave 18.5 MB each.

### Measuring

- **Every PR is gated on counts that don't vary between runs:** allocations per operation from JMH's GC profiler, bytes sent, listeners registered, index nodes visited, and draw calls recorded by a test implementation of `QuestCanvas`. Any increase on a hot path fails the PR.
- **Timing runs nightly** in two places:

  | Runner | Hardware | Used for |
  |---|---|---|
  | GitHub's standard Linux runner | 4 shared vCPUs, no GPU | The absolute budgets above. Closer to a player's machine than ours |
  | Reference machine, self-hosted | i9-14900K, 64 GB RAM, RTX 5090, Windows 11 | Regressions: low noise, so a 5% slowdown is real. The only runner with a GPU, so it runs real frame-time tests of the quest map |

  Results are stored and charted per runner. A budget breach on GitHub's runner, or a slowdown on either runner for three nights in a row (more than 10% on GitHub's, more than 5% on the reference machine), opens an issue. Timing never blocks a PR.
- **The reference machine runs only our own branches.** A self-hosted runner on a public repository would run code from anyone's pull request, so its workflow triggers only on `schedule` and `workflow_dispatch` for `dev` and `main`, never on `pull_request`. Workflows from fork PRs need the owner's approval in the repository settings. When the machine is off, the nightly run is skipped and GitHub's runner still reports.
- **spark** profiles are attached to any PR that changes a hot path.

Milestone 0 builds the scale fixture and the benchmarks, and measures the budgets. A budget only goes up with a written reason in this file.

## Screen

The book opens from a keybind, a button in the inventory screen, and an optional book item. Each can be turned off in the book file.

All screens are built on our own UI toolkit in `common/.../client/ui/`: layout, scrolling, focus, text input and text editing. Depending on a UI library mod would make every pack install it and tie our release schedule to it. Every widget is built so keyboard and controller input can be added without changing it; that input is an [experimental feature](FEATURES.md#accessibility).

Chapters are listed on the left. The quest map pans and zooms. Selecting a quest opens a detail panel on the right instead of a modal, so the map stays visible. Search covers titles, descriptions and item names across all chapters the player can see.

### Toolkit cost

The toolkit spike (#9) built these parts, in lines of Java:

| Part | Code | Tests | What took the work |
|---|---|---|---|
| Drawing: `QuestCanvas`, `GuiGraphicsCanvas`, `CanvasScreen` | 313 | 256 | Lines exactly one screen pixel wide at every GUI scale. Nine-slice with a border set by the theme, which `GuiGraphics` can't do |
| Scrolling: `Scroller`, `Scrollbar`, `ScrollList` | 220 | 279 | Little. 10,000 and 1,000,000 rows give the same number of draw calls |
| Plain text editing: `TextLayout`, `EditableText`, `UndoHistory`, `TextArea`, clipboard and glyph widths | 841 | 1,013 | Line breaks that match vanilla's `StringSplitter`, carets that never split a surrogate pair, AltGr arriving as Ctrl+Alt on Windows, and selection across wrap points |
| Quest text markup: the `text` parser and `MarkupLayout` | 713 | 351, and a 1,300-line fixture | Item chips and images that never break, lines as tall as their tallest piece |

Tests run 0.5 to 1.3 times the code, not counting the fixture. Vanilla's `MultiLineEditBox` was rejected; [#152](https://github.com/TJKDev1/custom-questing/pull/152) lists why.

Things the spike found that the rest of the toolkit has to handle:

- **Every `fill` and `text` is a GPU draw.** `GuiGraphics` flushes after each one, about 4 to 5 µs per call on the reference machine. Lines already batch. The quest map's 2 ms budget for 1,000 nodes needs fills, text and sprites batched too.
- **No inline IME composition.** Minecraft 1.21.1 ships LWJGL 3.3.3, built on GLFW 3.4, which has no preedit callback, so the toolkit can't show text while it's being composed. `TextArea` takes committed text through `charTyped` and joins surrogate pairs. Committed CJK text and emoji sent as window messages arrive that way on both loaders. No one has typed through a real non-Latin input method yet, and [#9](https://github.com/TJKDev1/custom-questing/issues/9) stays open for that check.
- **Input routing is by hand.** `UiTestScreen` passes each event to each widget itself. Forms need focus, Tab order and a layout that places widgets, which the spike didn't build.

The Stable 1.0 in-game editor still needs, by the sizes above:

| Part | Estimate | Basis |
|---|---|---|
| Focus, Tab order and event routing | 200 lines | The routing `UiTestScreen` does by hand, made general |
| Row and column layout for forms | 300 lines | Every bound in the spike is set by hand in `init` |
| Single-line field, button, checkbox, number field | 400 lines | The single-line field is `EditableText` without wrapping |
| Searchable list for items, registries and quests | 300 lines | `ScrollList` and a single-line field |
| Batched fill, text and sprite drawing | 300 lines | The line batching in `GuiGraphicsCanvas` |

That's about 1,500 lines of code and as many of tests, about three quarters of the spike's 2,087 lines of code. The quest map ([#119](https://github.com/TJKDev1/custom-questing/issues/119)) isn't counted here.

**WYSIWYG editing in game is realistic as the experimental feature it is in [FEATURES.md](FEATURES.md), and not for Stable 1.0.** It costs about as much again as plain text editing, about 800 lines of code and 1,000 of tests, for these reasons:

- `Block` and `Run` keep no source offsets. A caret in rendered text can't map back to the Markdown until the parser records where each run came from.
- `TextArea` assumes one font, a fixed 9-pixel line, and one character per caret step. Caret placement, selection and hit testing need rewriting over `MarkupLayout`, where bold glyphs are wider, an item chip is 16 pixels, and lines vary in height.
- Bold, italic and tags need buttons to toggle and insert them.

`UndoHistory` and the `charTyped` path carry over as they are, if every WYSIWYG edit is an edit to the Markdown source.

### Default theme

Modern and flat:

- Dark translucent panels, 1-pixel lines, no textures behind text.
- Muted base colors and one accent color, used only for quests the player can start now. Completed quests are quieter than available ones, so the eye lands on what to do next.
- Each quest state has its own node shape and icon as well as a color, so the map reads without color vision.
- Everything renders at the screen's real resolution at every GUI scale.

### Themes

A theme JSON sets nine-slice panel textures, node shapes, dependency line styles, colors per quest state, background layers with a parallax factor each, and the [sound events](#sounds-and-toasts) the book plays. Every value has a default; a theme overrides only what it changes. The web editor reads the same theme files so its preview matches the game. `format/schema/theme.json` describes the file.

The default theme is `assets/customquesting/customquesting/theme/default.json`, and its values live only in that file. A book selects a theme by id. Themes load on every client resource reload:

- Each pack's copy of a theme file applies over the copies in lower packs, so a resource pack can change one value of a theme, including the default theme.
- The default theme's copy in the mod's jar is always the lowest copy, even if a pack's filter hides it.
- Keys the mod doesn't know are ignored, and the schema allows them.
- Every other theme applies over the default theme, so a value it leaves out comes from the default theme.
- If a copy is broken, the loader logs a `warn` with the file, the pack, the JSON path and the reason, and skips that copy.
- A book naming a theme that no pack ships gets the default theme.

Each quest state has a node shape, an icon and a color. Shapes and icons are GUI sprites, and the default theme's shapes are white so the state's color tints them. A quest's `shape` names a sprite in the folder of the state's shape, so `hexagon` with the default theme is `customquesting:theme/shape/hexagon`. Dependency lines take the theme's `lines` colors: `color`, and `highlight` for the lines and outline of the quest under the cursor.

| State | Key | Meaning | Default shape and icon |
|---|---|---|---|
| Locked | `locked` | A dependency isn't complete | Square, lock |
| Available | `available` | The player can start the quest now. The only state in the accent color | Circle, exclamation mark |
| In progress | `in_progress` | At least one task has progress | Diamond, three dots |
| Complete with unclaimed rewards | `unclaimed` | Every task is done, and a reward is unclaimed | Hexagon, star |
| Complete | `complete` | Every task is done and every reward claimed | Rounded square, check mark |
| Error | `error` | The loader skipped the quest file. Only operators see it; see [bad data](FORMAT.md#bad-data) | Triangle, cross |

### Theme fonts

A theme's `font` is a vanilla font id, and the screen measures and draws all its text in that font. The default theme uses `minecraft:default`. To use a TrueType font, ship the font file and a font definition in a resource pack:

```json
{
  "providers": [
    {
      "type": "ttf",
      "file": "examplepack:serif.ttf",
      "size": 9,
      "oversample": 2
    }
  ]
}
```

Saved as `assets/examplepack/font/serif.json`, with the font in `assets/examplepack/font/serif.ttf`, it's the font `examplepack:serif`. The theme selects it with `"font": "examplepack:serif"`. See the [font provider reference](https://minecraft.wiki/w/Resource_pack#Fonts) for the other fields.

If no pack ships the definition for a theme's font, the loader logs a `warn` naming the theme and the font, and the theme uses `minecraft:default`. Text is 9 pixels per line in every font, as in vanilla, so set `size` so that the glyphs fit.

### Sounds and toasts

The book's buttons and list rows play vanilla's button click. Buttons are vanilla widgets and play it themselves; list rows play the theme's `sounds.click`. When the player's team completes a quest, the client shows a vanilla toast with the quest's title and plays a sound. If the quest has rewards the player claims by hand, including a `choice` in an `auto` quest, the toast says they're ready to claim and plays a second sound instead. FTB Quests does the same, and players coming from it expect it.

| Theme key | Played when | Default sound event |
|---|---|---|
| `sounds.click` | A list row is clicked | `minecraft:ui.button.click` |
| `sounds.quest_completed` | The team completes a quest in a book with this theme | `customquesting:quest.completed` |
| `sounds.rewards_ready` | The team completes a quest with rewards to claim by hand | `customquesting:quest.rewards_ready` |

The mod registers its sound events and lists them in `assets/customquesting/sounds.json`, so a resource pack can replace the sounds without a theme, and `/playsound` can play them. Sounds and toasts set per quest in the quest file are an [experimental feature](FEATURES.md#quest-screen).

## Mod integrations

[COMPAT.md](COMPAT.md) lists every integration and the abstraction it implements.

Each integration is its own Gradle subproject in `compat/<modid>/`, compiled against that mod and against `common`. Integrations that work through a cross-loader API, like JEI's, build once for both loaders; the rest have a NeoForge or Fabric source set. Each has one descriptor class, which the core loads by name only after confirming the mod is present. Nothing outside `compat/<modid>/` references the mod, so a missing optional mod can never cause `NoClassDefFoundError`. ArchUnit enforces this in every module; see [CODE_STYLE.md](CODE_STYLE.md#boundaries). When the mod has no event for a change the integration needs, the module can add a mixin on the mod's classes. The module's own mixin config has a plugin that lists the mixin only when the mod's class file is present, without loading the class, and doesn't require its injections, so a server without the mod, or with a version that changed them, starts normally. The production server check has a scenario with the mod installed, which checks that the mixin applied.

An optional library that one loader calls, such as fabric-permissions-api for permission checks on Fabric, implements none of the abstractions in COMPAT.md. It's a `compat/<modid>/` package inside that loader's module instead of a subproject, with no descriptor and no row in COMPAT.md. The loader module loads its one class by name after checking the mod is present, and the same ArchUnit rules apply.

## API

The `customquesting-api` artifact lets other mods register task types, reward types, resource types, stores, player values, conditions, link schemes, hint consumers and text tags, and listen to quest events. A task type is a codec, a stream codec, a client renderer and a progress handler.

The mod id is `customquesting`. The artifact publishes to Maven Central under the group `io.github.tjkdev1.customquesting`; see [RELEASES.md](RELEASES.md#publishing).

At Stable 1.0, task and reward registration and quest events are frozen: they don't break within a major version. Every other part of the API carries `@ApiStatus.Experimental` until an official addon or a tier 2 integration has used it; see [RELEASES.md](RELEASES.md#versions).

## Addons

An addon is a mod built on `customquesting-api`. It can ship three things:

- **Java code** registering into the API.
- **Data types without Java:** task, reward and condition types defined in datapacks or scripts, built from the [task shapes](COMPAT.md#task-shapes).
- **An editor plugin:** forms, previews and panels for the web editor; see [EDITORS.md](EDITORS.md#security).

### Official addons

We build these ourselves, on the public API only. If one needs something the API lacks, the API changes, not the addon.

| Addon | Contents | Why it isn't in the core |
|---|---|---|
| Economy | Points, reward shop | A gameplay system many packs don't want |
| NPCs | Quest NPCs, models, dialogue screens | Adds entities and art; overlaps existing NPC mods |
| Titles | Titles and badges in chat, tab list and profiles | Chat and tab list mods often clash |
| Challenges | Wave defense and arenas | A game mode, not a quest feature |
| Network | Cross-server progress through MySQL or Redis | Needs a database |
| Web | Dashboard and read-only public data API | Runs an HTTP server |
| Discord | Bot and webhooks | Needs a bot token |
| Analytics | Opt-in stuck-point statistics | Player data; installing it is the opt-in |

Official addons are built while their parts of the API are still experimental. Economy comes first: it needs a resource type, a screen, a reward and an editor plugin, so it tests the most of the API.

## Open decisions

- **Editor UI framework:** decided: React 19. See [EDITORS.md](EDITORS.md#web-editor).
- **Editor host:** decided: GitHub Pages at `https://tjkdev1.github.io/custom-questing/`, deployed from CI. It costs nothing, needs no domain, and is served over HTTPS. The trusted origin is `https://tjkdev1.github.io`; see [EDITORS.md](EDITORS.md#security). See [issue #203](https://github.com/TJKDev1/custom-questing/issues/203).
- **`ponder` task:** decided: none in Stable 1.0. Every other task is checked on the server, and a modified client could complete one the client reports; see [COMPAT.md](COMPAT.md#scene-completion). It can return as an experimental task if packs ask for it. See [issue #219](https://github.com/TJKDev1/custom-questing/issues/219).
- **Maven host:** decided: Maven Central; see [API](#api) and [issue #232](https://github.com/TJKDev1/custom-questing/issues/232).
- **Desktop wrapper:** decided: none in Stable 1.0. The hosted editor covers editing without the game. The desktop app stays experimental, and its wrapper is chosen when it's built. See [issue #278](https://github.com/TJKDev1/custom-questing/issues/278).
