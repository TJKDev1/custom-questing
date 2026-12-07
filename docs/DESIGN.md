# Design

Status: draft. [Milestone 0](RELEASES.md#milestone-0-spikes) is in progress on `dev`, and nothing is released yet. This file records decisions and the reason for each. A PR that changes a decision updates this file in the same PR.

| File | Covers |
|---|---|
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

The users are pack authors, so the version is the one content packs use. Modrinth search on 2026-12-06 listed 5,377 modpacks for 1.21.1 and between 1,143 and 1,734 for each of 26.1.2, 26.2 and 26.3. The most-downloaded 26.x packs are performance and vanilla-plus packs, which rarely ship quests. The big content packs, including the two largest Cobblemon packs, are on 1.21.1. Create, Ponder, Cobblemon, EMI and Mekanism had no 26.x build.

1.20.1 lists 7,429 packs but runs on legacy Forge and pre-component item NBT. Supporting it would mean a third loader and a second item format.

```
common/        game logic and API; vanilla, DFU, JSpecify, JetBrains annotations, fastutil and SLF4J only
common-exp/    experimental features; see RELEASES.md
neoforge/      ModDevGradle; event wiring
fabric/        Fabric Loom; event wiring
compat/<mod>/  one subproject per integration; see Mod integrations
format/        JSON Schema and fixture packs: the contract between mod and editor
editor/        web editor (TypeScript)
docs/
```

The layout follows MultiLoader-Template. Loader-specific calls go through interfaces in `common/.../platform/`, resolved with `ServiceLoader`. We don't use Architectury API: it would add a runtime dependency every player has to install, to save us writing a few interfaces. On Fabric the mod requires Fabric API, which nearly every Fabric pack has. Without it, a Fabric server prints our messages as translation keys, because only Fabric API loads mod lang files on the server.

Every dependency version is pinned in `gradle/libs.versions.toml`, and Gradle downloads sources for each. That catalog is the "pinned version" CODE_STYLE and CLAUDE.md refer to.

### Moving to 26.x

We build on 1.21.1 first and move to 26.x later. Once the 26.x version ships, 1.21.1 gets no further releases. Building forward is easier than backporting, and every mod we test against runs on 1.21.1 today.

Quest files carry over. A pack that moves to the 26.x version keeps its book without converting it, apart from ids of items Mojang or a mod renamed, and values whose Mojang codec changed. Those values sit in item filter `components` and `predicate`, and `criterion` task `conditions`. The [format migrations](#versions) handle both. Our own [item filter](#item-filters) keeps vanilla codec changes out of most files.

The table compares the 1.21.1 jar we build against (NeoForm `1.21.1-20240808.144430`) with the 26.1.2 jar. We compiled `common`'s main, test, GameTest and benchmark sources against 26.1.2 after the renames below, and every vanilla API in the compile errors has a row. The Fabric and NeoForge modules weren't compiled. Instead, `javap` checked every class and member their mixins target, and every vanilla method they override. Loader APIs aren't in the table.

| Area | Change in 26.1.2 | Port cost |
|---|---|---|
| Jar | No obfuscation, under Mojang's names. Class files are version 69 (Java 25); 1.21.1's are 65 (Java 21) | Toolchain bump. No renaming beyond Mojang's own, since every module uses Mojang mappings |
| Renames | `ResourceLocation` is `Identifier`. Package `advancements.critereon` is `advancements.criterion`. `net.minecraft.FileUtil` is `net.minecraft.util.FileUtil`. `DimensionTransition` is `TeleportTransition`, and `ServerPlayer.changeDimension` is `teleport`. `ClickType` is `ContainerInput`. `Cow`, `Wolf` and `Villager` moved into subpackages | Find and replace |
| Criterion hooks | Unchanged: `PlayerAdvancements.award`, `registerListeners(ServerAdvancementManager)` and the `player` field, `CriterionTrigger.addPlayerListener`, `removePlayerListener` and `Listener`, `Criterion`, the `Advancement` constructor and `AdvancementHolder` | None. Both loaders' `PlayerAdvancements` mixins apply as written |
| Packs and reload | Unchanged: the `PackRepository` constructor and `sources` field, `RepositorySource`, the `Pack`, `Pack.Metadata`, `PackLocationInfo` and `PackSelectionConfig` constructors, `PathResourcesSupplier`, the `KnownPacksManager` constructor's call to `createVanillaTrustedRepository`, and `SimplePreparableReloadListener.prepare` and `apply`. `PreparableReloadListener.reload` takes a `SharedState`, an `Executor`, the `PreparationBarrier` and an `Executor`, instead of the barrier, a `ResourceManager`, two `ProfilerFiller`s and two `Executor`s | The Fabric mixins apply as written. The reload listener `CustomQuestingFabric` registers with Fabric API overrides `reload`, so it changes |
| Command permissions | `Commands.LEVEL_GAMEMASTERS` and the other levels are `PermissionCheck` objects, not `int`. `CommandSourceStack.hasPermission(int)` is gone, and `Commands.hasPermission(PermissionCheck)` builds the `requires` predicate | One line per command |
| Screen drawing | `Screen.render(GuiGraphics, ...)` is `extractRenderState(GuiGraphicsExtractor, ...)`. Drawing adds elements to a `GuiRenderState` instead of writing to a buffer source, and `flush` is gone. `drawString` is `text`, `renderItem` is `item`, `renderTooltip` is `setTooltipForNextFrame`, `blitSprite` takes a `RenderPipeline`, and `pose()` is a 2D `Matrix3x2fStack` instead of a `PoseStack`. `fill`, `enableScissor` and `disableScissor` keep their signatures | `GuiGraphicsCanvas`, `CanvasScreen` and the ArchUnit rule that names `GuiGraphics`, if the drawing rule in [CODE_STYLE.md](CODE_STYLE.md#porting) holds |
| Screen input | `mouseClicked`, `mouseReleased` and `mouseDragged` take a `MouseButtonEvent` instead of coordinates and a button. `keyPressed` takes a `KeyEvent`, and `charTyped` a `CharacterEvent`. `mouseScrolled` is unchanged. The `KeyMapping` constructor takes a `KeyMapping.Category`, made from an `Identifier`, instead of a category translation key | The input handlers of every screen, which the drawing rule doesn't cover. Today that's `UiTestScreen` and `UiTestKey` |
| `SavedData` | Not used yet; [progress](#progress-and-teams) will use it. 1.21.1 saves through `SavedData.save(CompoundTag, HolderLookup.Provider)` and a `SavedData.Factory` keyed by a string, to `data/<name>.dat`. 26.1.2 has no `save` method. A `SavedDataType(Identifier, Supplier, Codec, DataFixTypes)` encodes the data with its `Codec` to `data/<namespace>/<path>.dat`, and `MinecraftServer.getDataStorage()` adds a store per server next to each level's | Progress already gets a `Codec` under [CODE_STYLE.md](CODE_STYLE.md#minecraft-specifics). The load and save code changes, and existing progress files move to the new path |
| Data components | 110 item component types, up from 57. `fire_resistant`, `hide_tooltip` and `hide_additional_tooltip` are gone, replaced by `damage_resistant` and `tooltip_display`. All 9 components with a `show_in_tooltip` field lose it: `attribute_modifiers`, `enchantments`, `stored_enchantments`, `can_place_on`, `can_break`, `dyed_color`, `trim`, `jukebox_playable` and `unbreakable`. `food` keeps only `nutrition`, `saturation` and `can_always_eat`. Values whose shape changed include an integer `custom_model_data` and a string `lock`. 26.1.2's `DataComponentPatch.CODEC` rejects a removed component, a changed shape, and `dyed_color` with `show_in_tooltip`. It accepts `food` with `eat_seconds` or `effects`, and `unbreakable` with `show_in_tooltip`, and drops those fields without an error | [Item filter](#item-filters) `id` and `tag` carry over. A [format migration](#versions) rewrites each changed `components` value, `predicate` and `criterion` task `conditions`. Without one, some fail to load and some lose a field silently |
| Tests | `@GameTest`, `@GameTestGenerator` and `TestFunction` are gone. A test is a `Consumer<GameTestHelper>` in `Registries.TEST_FUNCTION`, run by a `GameTestInstance` in `Registries.TEST_INSTANCE`. `GameTestAssertException` takes a `Component` and an `int`. `CriterionTriggerInstance.validate` takes a `ValidationContextSource` instead of a `CriterionValidator`. `ServerPlayer.server` is private, and `level().getServer()` reaches the server. `Entity.kill()` takes a `ServerLevel`, and `moveTo` is `snapTo`. `ServerboundInteractPacket` has no factory methods. `ConsumeItemTrigger.TriggerInstance.usedItem(ItemLike)` also takes a `HolderGetter<Item>`, and the `Inventory` constructor takes an `EntityEquipment`. `SoundEvent.getLocation()` is `location()`, and `ClientboundPlayerPositionPacket.getId()` is `id()` | Every GameTest class registers again, on both loaders. The rest is about one line per call, in tests and benchmarks |
| Libraries | DataFixerUpper 8.0.16 is 9.0.19, where `Codec.unit` is `MapCodec.unitCodec`. authlib 6.0.54 is 7.0.63, where `GameProfile.getId()` is `id()` | Find and replace |

**When to move:** when Create and Cobblemon both ship builds for a 26.x version. Re-check before Stable 1.0. We never maintain both versions at once.

## Where quest data lives

Quest definitions are server data and load as datapack resources, under our own folder so other mods' data can't collide with them:

```
data/<namespace>/customquesting/book/<book>.json
data/<namespace>/customquesting/chapter/<chapter>.json
data/<namespace>/customquesting/quest/<chapter>/<quest>.json
```

Mods can ship chapters inside their jar, and packs can override or remove any shipped file with a higher-priority datapack. A chapter names the book it belongs to and an `order` key, so a mod's shipped chapter lands in a defined place in the pack's book.

The mod registers `config/customquesting/pack/` as an always-on datapack and resource pack. A pack author edits one folder that applies to every world, and lang files and images in it reach clients.

The pack's id is `customquesting/pack`, and the folder needs no `pack.mcmeta`. It's a required pack at the top of the list, and vanilla adds required packs back whenever it rebuilds a pack selection. A new world enables it, a world whose `level.dat` disables it enables it again, and the pack screens can't remove it. NeoForge adds it through `AddPackFindersEvent`. Fabric API for 1.21.1 adds packs only from inside a mod jar, so on Fabric a mixin adds it to every `PackRepository`.

The pack stays out of one repository: the vanilla-only one a client decodes a server's known packs with. Otherwise a client's own folder would override registry data the server didn't send. NeoForge skips it when `AddPackFindersEvent.isTrusted()` is true; on Fabric a client mixin on `KnownPacksManager` removes it.

Being required matters in two more cases:

- `/datapack disable customquesting/pack` reloads without the folder's files but leaves the pack selected, so the next `/reload` or restart loads them again.
- `--safeMode` loads only vanilla data, plus required packs, so it still loads the folder.

Appearance is client data: `assets/<namespace>/customquesting/theme/<theme>.json` plus textures. A player can restyle the book with a resource pack without touching quest logic.

Clients never read quest files; see [Sync](#sync).

### Reloading

`/reload` reloads everything, but rebuilds recipes, tags and advancements too, which takes tens of seconds in large packs. Editing never waits for it.

Editors write to `config/customquesting/pack/` and call a quest-only reload. It re-reads changed files in that folder from disk, applies them to the in-memory index over the last datapack load, and sends players the affected chapters. Quests shipped by mods or other datapacks change only through `/reload`.

The quest-only reload lists the folder's `data/<namespace>/customquesting/` JSON files with their modification times. It re-reads the files that changed since the last datapack load or quest-only reload, and looks each one up in the packs of the last datapack load, top first. A higher pack still overrides the folder, and a deleted file falls back to the copy in a lower pack, so a following `/reload` gives the same result. Pack filters in a `pack.mcmeta` aren't applied. Until milestone 1 brings the editors' call, `/customquesting reload` runs it, at permission level 2.

| Files in the folder | Changed | Median time |
|---|---|---|
| 1 | 1 | 0.6 ms |
| 1,000 | 1 | 2.3 ms |
| 1,000 | 1,000 | 149 ms |

Measured on the [reference machine](#measuring), with the folder on a Samsung 990 PRO SSD, in a NeoForge GameTest server. Each number is the median of 10 runs after 3 warm-up runs, timing the reload alone, with quest files of about 200 bytes. The spike's index keeps each file's text, so parsing and linking quests in milestone 1 add to these times.

## File format

JSON, validated by the schemas in `format/schema/`. Datapacks are already JSON, and VS Code, IntelliJ and the web editor all validate and autocomplete it from a schema. JSON has no comments; quests have a `notes` field for authors.

One quest per file, so two authors editing different quests never produce a merge conflict. A quest's id is its path: `data/examplepack/customquesting/quest/getting_started/iron_pickaxe.json` is `examplepack:getting_started/iron_pickaxe`. Readable ids keep dependency lists readable. Moving a quest to another chapter changes its id; both editors rewrite every reference to it and add the old id to `previous_ids`.

```json
{
  "title": "Better Tools",
  "icon": "minecraft:iron_pickaxe",
  "position": [4, 2],
  "dependencies": ["examplepack:getting_started/iron"],
  "description": "Iron mines diamonds. Recipe: <item:minecraft:iron_pickaxe>.",
  "tasks": [
    { "id": "pickaxe", "type": "customquesting:item", "item": { "id": "minecraft:iron_pickaxe" } }
  ],
  "rewards": [
    { "id": "torches", "type": "customquesting:item", "item": { "id": "minecraft:torch" }, "count": 16 }
  ]
}
```

### Item filters

Tasks and rewards match items with our own filter, defined in the schema so the web editor can validate it and build forms for it:

| Field | Matches |
|---|---|
| `id` | One item |
| `tag` | Any item in a tag |
| `components` | Items whose data components include these values |
| `predicate` | A raw vanilla `ItemPredicate`, for cases the fields above can't express |

`components` values and `predicate` use Mojang's codecs, which have no JSON Schema and change between Minecraft versions. The web editor shows them as raw JSON. The game validates them on load, and through live sync while editing.

### Canonical form

Every file has one canonical serialization: two-space indent, keys in schema order, default values omitted, trailing newline. Both editors write canonical form, so saving an unchanged quest produces no diff. Both implementations test against the same files in `format/fixtures/canonical/`.

Files are written to a temporary file and renamed over the original, so a crash never leaves half a quest on disk.

### Versions

`book.json` carries `"format": 1`. When the format changes incompatibly, the number goes up and the change ships with a migration and a fixture for the old version. The mod migrates old files in memory.

The editors write the format the book declares, never a newer one, so the hosted editor can't upgrade a pack past what its installed mod reads. Upgrading is a separate action the author asks for, and the editor shows which mod version it needs.

### Bad data

A broken quest file never blocks the rest of the book and never stops a server from starting. The loader logs the file, the JSON path and the reason, then skips that quest. Quests that depend on a skipped quest stay locked. Operators see an error node at the quest's position and a warning on each dependent; players see nothing.

## Data model

**Book**: chapter groups, theme, claim default, how the book opens (keybind, inventory button, optional book item).

**Chapter**: book, order, title, icon, description, group, and background layers.

**Quest**: title, subtitle, description, icon, position, shape, size, dependencies, visibility, tasks, rewards, and these fields:

| Field | Values | Default |
|---|---|---|
| `visibility` | `visible`, `locked` (shown greyed), `hidden` (until dependencies are done), `secret` (until completed) | `visible` |
| `tasks_required` | `all`, `any` | `all` |
| `optional` | Doesn't count toward chapter completion | `false` |
| `claim` | `manual` (the player clicks Claim) or `auto` | From book |
| `previous_ids` | Old ids whose progress carries over after a rename or move | `[]` |
| `notes` | Author-only notes. Never sent to players | none |

Fields for experimental features, such as `repeat` and `exclusive`, are in [FEATURES.md](FEATURES.md) and marked experimental in the schema.

Dependencies are a list of quest ids, all required. `{ "any": [...] }` and `{ "count": 2, "of": [...] }` express the other cases.

Every task and reward has an `id`, unique within its quest. Editors generate it when the task or reward is added. Progress and claims are keyed by it, so reordering or inserting tasks never moves progress to the wrong one.

### Generic tasks

These work with every mod's content without compat code, because they match on registries, tags, advancement triggers and loader APIs. A dedicated integration is added only for things these can't express; see [COMPAT.md](COMPAT.md#when-a-mod-gets-a-dedicated-integration). Each task is built on one of the shapes in [COMPAT.md](COMPAT.md#task-shapes).

| Type | Completes when | Built on |
|---|---|---|
| `item` | The player has, or hands in, matching items. `from` picks the [stores](COMPAT.md#resources-and-stores) to search | Item resource |
| `fluid` | The player hands in a fluid amount | Fluid resource |
| `energy` | The player hands in an amount of energy | Energy resource |
| `xp` | The player has, or hands in, experience levels | XP resource |
| `craft` | The player crafts a matching result with any recipe type | `ItemStack.onCraftedBy`; no trigger fits, see below |
| `kill` | The player kills matching entities | `player_killed_entity` |
| `tame`, `breed` | The player tames or breeds matching entities | `tame_animal`, `bred_animals` |
| `block` | The player places or right-clicks a matching block | `placed_block`, `any_block_use` |
| `break` | The player breaks a matching block | Loader block-break event; vanilla has no trigger |
| `use` | The player eats or uses up a matching item | `consume_item` |
| `interact` | The player right-clicks a matching entity, and the click does something, such as feeding or shearing it | `player_interacted_with_entity` |
| `fish` | The player reels in a matching catch | `fishing_rod_hooked` |
| `enchant` | The player enchants a matching item | `enchanted_item` |
| `brew` | The player takes a matching potion from a brewing stand | `brewed_potion` |
| `trade` | The player trades with a villager or wandering trader | `villager_trade` |
| `location` | The player enters a dimension, biome, structure, or area | `location`, `changed_dimension` |
| `criterion` | Any registered advancement trigger fires with matching conditions | That trigger |
| `advancement` | The player earns an advancement | Advancement progress |
| `stat` | A vanilla or modded statistic reaches a value | Statistics |
| `observe` | The player looks at a matching block or entity | Raycast while the quest is tracked |
| `checkmark` | The player clicks it | Nothing |

Every counting task accepts `count` and `"distinct": true`, as in "eat 20 different foods". `criterion` conditions use the trigger's own Mojang codec; the web editor treats them like `predicate`.

"Built on" names the vanilla trigger where one exists. Every trigger in the table exists in 1.21.1. GameTests in `common/src/gametest` fire each one through the code the game runs for the action, from the packet handler where there is one. What they showed:

- `recipe_crafted` fires once per craft with the recipe id and the ingredients, never the amount. Shift-clicking two oak logs makes eight planks in two crafts and fires it twice. Its `recipe_id` condition is required, so a listener matches one recipe, not a result item. `inventory_changed` fires for every item that reaches the inventory, however it got there. Neither can count crafted items, so `craft` isn't a criterion task. NeoForge's `PlayerEvent.ItemCraftedEvent` fires only from the crafting grid's `ResultSlot`, with the stack's count before a shift-click moved it. Its `ItemSmeltedEvent` fires from the furnace result slot, and again with an empty stack after a shift-click. Neither fires for the stonecutter or smithing table. Fabric API for 1.21.1 has no crafting event.
- `craft` counts in a mixin at the head of `ItemStack.onCraftedBy(Level, Player, int)`, which gets the result and the amount the player took. The result slots of the crafting grid, furnace, blast furnace, smoker, smithing table and stonecutter call it, and so do modded result slots built like them. The villager trade slot calls it too, so the mixin skips calls while a `MerchantMenu` is open. It gets an amount of 0 in two cases, which don't count until #77: a shift-click from the stonecutter or smithing table, and a number-key take from a furnace-type slot, which doesn't override `Slot.onSwapCraft`. The crafter calls `onCraftedBySystem`, which has no player, so its crafts don't count. The cartography table, loom and anvil call neither.
- `default_block_use` fires only when the block reacts to the click without using the held item, as a note block does. `item_used_on_block` fires when the held item is used on the block, whether the block takes it, as a composter takes seeds, or the item acts, as a block item does when it places a block against it. `any_block_use` fires for both, so `block` uses it for right-clicks. Placing a block against a matching block counts as right-clicking that block.
- `player_interacted_with_entity` fires only when the click does something. An empty hand on a cow fires nothing.
- `location` fires every 20 ticks while the player matches, so a `count` on a location task counts seconds.
- `consume_item` fires when food is eaten. Potions, milk, honey bottles and ominous bottles fire it from their own `finishUsingItem`, read in the source but not tested.
- `brewed_potion` fires whenever the player takes a potion out of a brewing stand's bottle slots, whether or not it brewed there. Putting a potion in and taking it out again completes a `brew` task. NeoForge's `PlayerBrewedPotionEvent` fires from the same `onTake`, so no loader event tells them apart either.
- `fishing_rod_hooked` fires when the player reels in during a bite, with the caught items. In the source, `FishingHook.retrieve` also fires it for a hooked entity, with no items, and fires nothing for a reel-in without a bite. The tests don't cover those two cases.
- `bred_animals` fires when the baby spawns, for the player who fed the parents.
- `tame_animal` fires once, when taming succeeds.
- `player_killed_entity`, `placed_block`, `changed_dimension`, `enchanted_item` and `villager_trade` fire once per kill, placement, dimension change, enchantment at an enchanting table and trade.

### Rewards

`item`, `xp`, `loot_table`, `command` (permission level 2, `@s` is the player), `choice` (the player picks N), `random` (weighted), `advancement` (grants one), `effect` (a mob effect).

### Quest text

Descriptions use a small markup: paragraphs, `**bold**`, `*italic*`, lists, and these tags:

| Tag | Renders as |
|---|---|
| `<item:id>` | Item chip; hover shows the tooltip, click opens recipes |
| `<ponder:id>` | Button that opens every Ponder scene of item `id`, from the first |
| `<ponder:id scene=id>` | Button that opens one Ponder scene of item `id`; see [COMPAT.md](COMPAT.md#ponder-links) |
| `<guide:mod:path>` | Link into Patchouli, GuideME, Modonomicon or Lavender; see [COMPAT.md](COMPAT.md#link-schemes) |
| `<quest:id>` | Link to another quest |
| `<image:path width=N>` | Image from a resource pack |
| `<key:id>` | The player's current binding for that key |

Any text field also accepts `{ "translate": "key", "fallback": "text" }`. Lang files go in the pack folder's `assets/`, which reaches clients because the folder is also a resource pack. The fallback shows when a client has no translation.

## Progress and teams

The server is the authority. Progress is stored per team in world `SavedData`, keyed by quest id and task id. Every player starts in a team of one. Team mods plug in through `TeamProvider`; see [COMPAT.md](COMPAT.md#abstractions).

Reward claims are recorded per player, not per team, so a claim follows the player across team changes.

| Case | Rule |
|---|---|
| A player joins a team | The player works on the team's progress. Their old progress stays with their old team |
| A player leaves a team | The player starts a team of one with a copy of the team's progress |
| Two teams merge | Completed quests and task counts are combined, taking the higher count |
| A player switches teams | Rewards they claimed stay claimed; rewards they never claimed can be claimed on the new team |
| A member is offline | Team progress still advances. Manual rewards wait for them; automatic rewards are given on their next login |
| The team mod is removed | Each player gets a team of one with a copy of their last team's progress |
| A fake player acts (deployers, auto-crafters) | Ignored, unless the task sets `"automation": true` |
| A spectator acts | Ignored |

When a pack updates its book, progress follows: `previous_ids` carries renames and moves, progress for removed quests is kept but unused, and a task whose definition changed keeps its count only if its type and filter are unchanged.

Progress is saved through `SavedData`. A copy of the previous save is kept as `customquesting_progress.dat.bak`, and each save records the format version it was written with.

## Scale

Target: a book of 10,000 quests in 200 chapters plays and edits without visible stalls. `format/fixtures/scale/` holds a generated book of that size.

**Server.** The loaded book is an index by id with forward and reverse dependency edges. Nothing iterates the whole book per tick or per event. Each team has a frontier: the quests that are available and incomplete. Only frontier tasks listen for events; see [COMPAT.md](COMPAT.md#criterion-tasks).

**Load.** Quest files are parsed in parallel, then linked into the index on the main thread.

### Sync

On join, the server sends a manifest: the chapter list with a content hash per chapter. The client asks for a chapter when the player opens it.

A chapter is sent in two parts:

- **Public part:** every quest that has `visible` or `locked` visibility. It's the same for every player, so the client caches it on disk, keyed by server and hash. After a reload, only chapters whose hash changed are fetched again.
- **Reveals:** `hidden` and `secret` quests the player's team can now see. Sent per team as they're revealed, never cached on disk.

Progress is sent per open chapter, plus changes to the frontier and pinned quests. Hidden and secret quests never reach a client that can't see them.

Search runs on the client, in the player's language. On the first search, the server sends an index of every quest the team can see: ids, title keys and the item ids in its tasks. The client resolves names from its own lang data.

The network protocol has its own version number. A client whose protocol differs from the server's is refused at join with a message naming both mod versions.

### Client

Each chapter's nodes sit in a spatial index. The map draws only what's on screen, batches dependency lines, and caches text layout. Both editors load chapters on demand and draw long lists virtually.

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

### Default theme

Modern and flat:

- Dark translucent panels, 1-pixel lines, no textures behind text.
- Muted base colors and one accent color, used only for quests the player can start now. Completed quests are quieter than available ones, so the eye lands on what to do next.
- Each quest state has its own node shape and icon as well as a color, so the map reads without color vision.
- Everything renders at the screen's real resolution at every GUI scale.

### Themes

A theme JSON sets nine-slice panel textures, node shapes, dependency line styles, colors per quest state, and background layers with a parallax factor each. Every value has a default; a theme overrides only what it changes. The web editor reads the same theme files so its preview matches the game.

## Mod integrations

[COMPAT.md](COMPAT.md) lists every integration and the abstraction it implements.

Each integration is its own Gradle subproject in `compat/<modid>/`, compiled against that mod and against `common`. Integrations that work through a cross-loader API, like JEI's, build once for both loaders; the rest have a NeoForge or Fabric source set. Each has one descriptor class, which the core loads by name only after confirming the mod is present. Nothing outside `compat/<modid>/` references the mod, so a missing optional mod can never cause `NoClassDefFoundError`. From the first compat module on, ArchUnit enforces this in every module; see [CODE_STYLE.md](CODE_STYLE.md#boundaries).

## API

The `customquesting-api` artifact lets other mods register task types, reward types, resource types, stores, player values, conditions, link schemes, hint consumers and text tags, and listen to quest events. A task type is a codec, a stream codec, a client renderer and a progress handler.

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

- **Maven host** for the API artifact. The mod id is `customquesting` and the Maven group is `io.github.tjkdev1.customquesting`.
- **`ponder` task.** Ponder has no completion event, but the client can read completion through public methods; see [COMPAT.md](COMPAT.md#scene-completion). Decide whether a task that the client reports is acceptable, given that a modified client can complete it, and whether a scene skipped to the end counts.
- **Editor UI framework:** decided: React 19. See [EDITORS.md](EDITORS.md#web-editor).
- **Desktop wrapper** for the editor app.
- **Editor site domain**, which the security rules in [EDITORS.md](EDITORS.md#security) name as a trusted origin.
