# Design

Status: draft. Nothing is built yet. This file records decisions and the reason for each. A PR that changes a decision updates this file in the same PR. [FEATURES.md](FEATURES.md) lists every feature and its track.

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
common/     game logic and API; imports vanilla only, never a loader
neoforge/   ModDevGradle; event wiring and NeoForge-only compat
fabric/     Fabric Loom; event wiring and Fabric-only compat
format/     JSON Schema and fixture packs: the contract between mod and editor
editor/     web editor (TypeScript)
docs/
```

The layout follows MultiLoader-Template. Loader-specific calls go through interfaces in `common/.../platform/`, resolved with `ServiceLoader`. We don't use Architectury API: it would add a runtime dependency every player has to install, to save us writing a few interfaces.

### Moving to 26.x

We build on 1.21.1 first and move to 26.x later. Once the 26.x version ships, 1.21.1 gets no further releases. Building forward is easier than backporting, and every mod we test against runs on 1.21.1 today.

Quest files carry over. A pack that moves to the 26.x version keeps its book without converting it, apart from ids of items Mojang or a mod renamed; the [format migrations](#versions) handle those.

Differences found in the 26.1.2 jar, compared against 1.21.7:

| Area | Change | Port cost |
|---|---|---|
| Names | 26.x ships without obfuscation, under Mojang's names | None, if every module uses Mojang mappings from the start |
| Java | Class files are version 69, so Java 25 | Toolchain bump |
| Renames | `ResourceLocation` is `Identifier`; package `advancements.critereon` is `advancements.criterion` | Find and replace |
| Criterion hooks | `SimpleCriterionTrigger`, `CriterionTrigger.Listener` and `PlayerAdvancements.award` have the same signatures | None |
| Screen drawing | `GuiGraphics` is replaced by `GuiGraphicsExtractor` | One class to rewrite, if the drawing rule in [CODE_STYLE.md](CODE_STYLE.md#porting) holds |

**When to move:** when Create and Cobblemon both ship builds for a 26.x version. Re-check before milestone 4. We never maintain both versions at once.

## Where quest data lives

Quest definitions are server data and load as datapack resources:

```
data/<namespace>/quests/book.json
data/<namespace>/quests/<chapter>/chapter.json
data/<namespace>/quests/<chapter>/<quest>.json
```

This gives us three things without extra code. `/reload` reloads quests. Mods can ship chapters inside their jar. Packs can override or remove any shipped file with a higher-priority datapack.

The mod registers `config/customquesting/pack/` as an always-on datapack, so a pack author edits one folder that applies to every world.

Appearance is client data: `assets/<namespace>/quest_themes/<theme>.json` plus textures. A player can restyle the book with a resource pack without touching quest logic.

Clients never read quest files. The server sends the resolved book on join and after each reload. Books are sent compressed. We measure real books before adding any client-side cache.

## File format

JSON, validated by the schemas in `format/schema/`. Datapacks are already JSON, Mojang codecs read it directly, and VS Code, IntelliJ and the web editor all validate and autocomplete it from a schema. JSON has no comments; quest descriptions and commit history carry intent.

One quest per file, so two authors editing different quests never produce a merge conflict. A quest's id is its path: `data/examplepack/quests/getting_started/iron_pickaxe.json` is `examplepack:getting_started/iron_pickaxe`. Readable ids keep dependency lists readable.

```json
{
  "title": "Better Tools",
  "icon": "minecraft:iron_pickaxe",
  "position": [4, 2],
  "dependencies": ["examplepack:getting_started/iron"],
  "description": "Iron mines diamonds. Recipe: <item:minecraft:iron_pickaxe>.",
  "tasks": [
    { "type": "customquesting:item", "item": { "items": "minecraft:iron_pickaxe" }, "consume": false }
  ],
  "rewards": [
    { "type": "customquesting:item", "item": "minecraft:torch", "count": 16 }
  ]
}
```

### Canonical form

Every file has one canonical serialization: two-space indent, keys in schema order, default values omitted, trailing newline. The editor and the in-game editor both write canonical form, so saving an unchanged quest produces no diff. Both implementations test against the same files in `format/fixtures/canonical/`.

### Versions

`book.json` carries `"format": 1`. When the format changes incompatibly, the number goes up and the change ships with a migration and a fixture for the old version. The mod migrates old files in memory; the editor migrates them on save.

### Bad data

A broken quest file never blocks the rest of the book and never stops a server from starting. The loader logs the file, the JSON path and the reason, then skips that quest. Operators see an error node at the quest's position; players see nothing.

## Data model

**Book**: chapter order, chapter groups, theme, how the book opens (keybind, inventory button, optional book item).

**Chapter**: title, icon, description, group, and background layers.

**Quest**: title, subtitle, description, icon, position, shape, size, dependencies, visibility, tasks, rewards, and these flags:

| Field | Values | Default |
|---|---|---|
| `visibility` | `visible`, `locked` (shown greyed), `hidden` (until dependencies are done), `secret` (until completed) | `visible` |
| `tasks_required` | `all`, `any` | `all` |
| `repeatable` | `false`, or a cooldown in ticks | `false` |
| `optional` | Doesn't count toward chapter completion | `false` |
| `previous_ids` | Old ids whose progress carries over after a rename | `[]` |
| `claim` | `manual` (the player clicks Claim) or `auto`; the book sets the default | From book |
| `notes` | Author-only notes. Never sent to players | none |

Dependencies are a list of quest ids, all required. `{ "any": [...] }` and `{ "count": 2, "of": [...] }` express the other cases.

### Generic tasks

These work with every mod's content without compat code, because they match on registries, tags, advancement triggers and loader APIs. A dedicated integration is added only for things these can't express; see [COMPAT.md](COMPAT.md#when-a-mod-gets-a-dedicated-integration). Each task is built on one of the shapes in [COMPAT.md](COMPAT.md#task-shapes).

| Type | Completes when | Built on |
|---|---|---|
| `item` | The player has, or hands in, matching items. `from` picks the [stores](COMPAT.md#resources-and-stores) to search | Item resource |
| `fluid` | The player hands in a fluid amount | Fluid resource |
| `energy` | The player hands in an amount of energy | Energy resource |
| `xp` | The player has, or hands in, experience levels | XP resource |
| `craft` | The player crafts a matching result with any recipe type | `recipe_crafted`, `inventory_changed` |
| `kill` | The player kills matching entities | `player_killed_entity` |
| `tame`, `breed` | The player tames or breeds matching entities | `tame_animal`, `bred_animals` |
| `block` | The player places or right-clicks a matching block | `placed_block`, `default_block_use` |
| `break` | The player breaks a matching block | Loader block-break event; vanilla has no trigger |
| `use` | The player eats or uses up a matching item | `consume_item` |
| `interact` | The player right-clicks a matching entity | `player_interacted_with_entity` |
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

Every counting task accepts `count` and `"distinct": true`, as in "eat 20 different foods".

Item matching uses vanilla's `ItemPredicate` codec, which already covers items, tags, data components and counts. We don't invent a matching syntax.

"Built on" names the vanilla trigger where one exists; the [criterion spike](COMPAT.md#criterion-tasks) confirms the mechanism. The names are from the 1.21.7 jar and get rechecked against the pinned version.

### Rewards

`item`, `xp`, `loot_table`, `command` (permission level 2, `@s` is the player), `choice` (the player picks N), `random` (weighted), `advancement` (grants one), `effect` (a mob effect).

### Quest text

Descriptions use a small markup: paragraphs, `**bold**`, `*italic*`, lists, and these tags:

| Tag | Renders as |
|---|---|
| `<item:id>` | Item chip; hover shows the tooltip, click opens recipes |
| `<ponder:id>` | Button that opens the Ponder scene |
| `<guide:mod:path>` | Link into Patchouli, GuideME, Modonomicon or Lavender; see [COMPAT.md](COMPAT.md#link-schemes) |
| `<quest:id>` | Link to another quest |
| `<image:path width=N>` | Image from a resource pack |
| `<key:id>` | The player's current binding for that key |

Any text field also accepts `{ "translate": "key" }` so packs can ship translations. The editor can move inline text into a lang file.

### Progress

The server is the authority. Progress is stored per team in world `SavedData` and keyed by quest id. Every player starts in a team of one. Team mods are used when installed; see `TeamProvider` in [COMPAT.md](COMPAT.md#abstractions).

When a pack updates its book, progress follows: `previous_ids` carries renames, progress for removed quests is kept but unused, and a task whose definition changed keeps its count only if its type and filter are unchanged.

## Scale

Target: a book of 10,000 quests in 200 chapters plays and edits without visible stalls. `format/fixtures/scale/` holds a generated book of that size, and CI runs the benchmarks below against it.

**Server.** The loaded book is an index by id with forward and reverse dependency edges. Nothing iterates the whole book per tick or per event. Each team has a frontier: the quests that are available and incomplete. Only frontier tasks listen for events; see [COMPAT.md](COMPAT.md#criterion-tasks).

**Sync.** On join, the server sends a manifest: the chapter list with a content hash per chapter. The client asks for a chapter when the player opens it and caches it on disk, keyed by server and hash. After `/reload`, only chapters whose hash changed are fetched again. Progress is sent per open chapter, plus changes to the frontier and pinned quests. Hidden and secret quests never reach a client that can't see them, so search runs on the server.

**Client.** Each chapter's nodes sit in a spatial index. The map draws only what's on screen, batches dependency lines, and caches text layout.

**Editors.** Both editors load chapters on demand and draw long lists virtually.

**Load.** Quest files are parsed in parallel on server start and `/reload`, then linked into the index on the main thread.

Performance is a feature of this mod, not a cleanup task. The budgets below apply to the scale fixture on a mid-range machine. A PR that breaks one doesn't merge.

| Benchmark | Budget |
|---|---|
| Load or `/reload` of the scale fixture | Under 1 s |
| Server memory held by the loaded scale fixture | Under 64 MB |
| Join sync | Under 20 KB sent |
| Opening an uncached 100-quest chapter | Under 50 ms to first frame |
| Opening a cached chapter | Under 10 ms to first frame |
| Quest map with 1,000 nodes on screen | Under 2 ms of CPU per frame |
| Server tick cost, 20 players working through the frontier | Under 0.25 ms |
| Allocations per event on the frontier path | Zero |
| Web editor opening the scale fixture | Under 1 s to an interactive map |

### Measuring

- **JMH** benchmarks cover pure logic: parsing, the index, the frontier, layout, sync encoding.
- **GameTests** with a timer cover the server tick. **A client harness** renders the map offscreen for frame cost.
- **Allocations per operation** come from JMH's GC profiler. They don't vary between runs, so CI fails a PR on any increase on a hot path.
- **Time** varies on shared CI machines. CI fails a PR that is more than 10% slower than `main` on the same runner, measured over several forks. It also fails on any breach of a budget.
- **spark** profiles are attached to any PR that changes a hot path.

The milestone 0 spike builds the scale fixture and the harness, and measures the budgets. A budget only goes up with a written reason in this file.

## Screen

The book opens from a keybind, a button in the inventory screen, and an optional book item. Each can be turned off in `book.json`.

All screens are built on our own UI toolkit in `common/.../client/ui/`: layout, scrolling, focus, text input and rich text editing. Depending on a UI library mod would make every pack install it and tie our release schedule to it. Every widget works with mouse, keyboard and controller.

Chapters are listed on the left. The quest map pans and zooms. Selecting a quest opens a detail panel on the right instead of a modal, so the map stays visible. Search covers titles, descriptions, and the names of items in tasks and rewards, across all chapters. Pinned quests appear in a small HUD tracker.

### Default theme

Modern and flat:

- Dark translucent panels, 1-pixel lines, no textures behind text.
- Muted base colors and one accent color, used only for quests the player can start now. Completed quests are quieter than available ones, so the eye lands on what to do next.
- Each quest state has its own node shape and icon as well as a color, so the map reads without color vision.
- Everything renders at the screen's real resolution at every GUI scale. Book text has its own size setting.

### Themes

A theme JSON sets nine-slice panel textures, node shapes, dependency line styles, colors per quest state, and background layers with a parallax factor each. Every value has a default; a theme overrides only what it changes. The web editor reads the same theme files so its preview matches the game.

## Mod integrations

[COMPAT.md](COMPAT.md) lists every integration, the extension point it implements, and its milestone.

Each integration lives in `compat/<modid>/`. Only a guard class, which checks that the mod is loaded, references it. A missing optional mod must never cause `NoClassDefFoundError`. ArchUnit enforces this; see [CODE_STYLE.md](CODE_STYLE.md).

## API

The `customquesting-api` artifact lets other mods register task types, reward types, resource types, stores, player values, conditions, link schemes, hint consumers and text tags, and listen to quest events. A task type is a codec, a stream codec, a client renderer and a progress handler. In the stable channel, the API doesn't break within a major version.

## Addons

An addon is a mod built on `customquesting-api`. It can ship three things:

- **Java code** registering into the API.
- **Data types without Java:** task, reward and condition types defined in datapacks or scripts, built from the [task shapes](COMPAT.md#task-shapes).
- **An editor plugin:** forms, previews and panels for the web editor; see [Security](#security).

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

Official addons are built in the experimental channel while the API can still change. Economy comes first: it needs a resource type, a screen, a reward and an editor plugin, so it tests the most of the API.

## Editors

The web editor and the in-game editor are equal: same capabilities, both write [canonical form](#canonical-form), and both test against the same fixtures.

### Web editor

One web app, delivered three ways:

| Delivery | How it reaches files and the game |
|---|---|
| Hosted site | Opens a pack folder through the File System Access API in Chromium; other browsers import and export a zip |
| Served by the game client | The client mod serves the editor on localhost and relays live edits to the game |
| Desktop app | The same build in a desktop wrapper with direct file access |

The editor needs item names, icons and tags for whatever mods the pack has. Minecraft's assets can't be redistributed and every pack differs, so the mod exports them. `/customquesting editor export`, a client command, renders every registered item icon into a sprite atlas and writes `editor-data/` into the pack folder: registry ids, translated names, tags, entity types, biomes, structures, advancements, triggers and Ponder scene ids. Run it again after changing the mod list. `editor-data/` is generated and belongs in `.gitignore`. Without it, the editor still works with raw ids and placeholder icons. When served by the game client, the editor reads the same data live.

The editor reimplements layout and theme rendering in TypeScript, which can drift from the Java version. Both implementations test against the expected node rectangles in `format/fixtures/layout/`.

### In-game editor

Built on the UI toolkit. On a server, edits go to the server, which checks permission, validates them, and writes them to `config/customquesting/pack/`.

### Live sync

`/customquesting editor open` starts the local editor server in the game client and opens the browser with a one-time token. The editor and the client then exchange edits both ways: edits appear in game as they're made, and the editor shows real progress and live registry data.

On a remote server, the client relays edits to the server, which applies them only if the player has edit permission. The server opens no port of its own. A direct connection to a server without a game client belongs in the Web addon.

Without live sync, the mod watches `config/customquesting/pack/` in singleplayer and reloads on change. On servers, use `/reload`.

### Permissions

| Permission | Default | Allows |
|---|---|---|
| `customquesting.edit` | Permission level 2 | Editing pack books |
| `customquesting.edit.personal` | Nobody | Players creating their own books, stored in the world |
| `customquesting.admin` | Permission level 2 | Admin commands: complete, reset, inspect |

`command` rewards run at permission level 2, so editing pack books never goes to anyone below that level.

## Security

Live sync and editor plugins are the two places where the mod accepts input from outside the game.

**Local editor server:**

- Listens on 127.0.0.1 only, on a random port, while the editor session is open.
- Every connection needs the session token. The token dies when the session closes or the game exits.
- Rejects requests whose `Origin` isn't the hosted editor or the local server itself, so other web pages can't reach it.

**Server side of live edits:**

- Every edit is checked for permission, schema validity and size, and rate limited per player.
- Every applied edit is logged with player, file and time in `logs/customquesting-edits.log`.

**Editor plugins:**

- Run in a sandboxed iframe with no file system or network access.
- Talk to the editor through a message API that exposes only the data their registered types need.
- A pack's plugins are listed and need the user's approval the first time that pack is opened. The desktop app applies the same rules.

## Release channels

One mod, two channels, from one source tree:

| Channel | Contents | Version example |
|---|---|---|
| Stable | Features on the Stable track in [FEATURES.md](FEATURES.md) | `1.2.0` |
| Experimental | Stable, plus every experimental feature | `1.3.0-exp.4` |

The channel is fixed at build time. Stable builds don't contain experimental code paths.

**Data between channels:**

- Stable books and saves always load in experimental builds.
- Experimental-only fields and types are marked in the schema. A stable build treats them as [bad data](#bad-data): it skips the affected quest and tells operators.
- An experimental build may change experimental formats. It migrates the previous experimental build's data or refuses to load it with a clear message. It never corrupts a world.

**Promotion to stable.** A feature moves to stable when:

- It ships in two experimental releases without a format change.
- Both editors support it.
- It has GameTests on every loader it supports, and docs.

**What experimental allows:** formats and APIs can change and rough edges are acceptable. Features still have tests before they ship.

## Milestones

| # | Milestone | Channel |
|---|---|---|
| 0 | Spikes: [criterion tasks](COMPAT.md#proving-it), UI toolkit text editing and scrolling on both loaders, scale fixture and benchmarks, Ponder completion hook | None |
| 1 | Format, loader, sync, progress, generic tasks and rewards, quest screen with the default theme | Experimental opens |
| 2 | Web editor (hosted), `editor-data` export | Experimental |
| 3 | In-game editor | Experimental |
| 4 | Recipe viewers, guide books, Ponder, team mods, the [abstractions](COMPAT.md#abstractions) | Stable 1.0 when done |

From milestone 1 on, experimental features from [FEATURES.md](FEATURES.md) and the Economy addon are built alongside. Dedicated integrations follow the tiers in [COMPAT.md](COMPAT.md#integrations).

## Open decisions

- **Maven group.** The mod id is `customquesting`; the Maven group isn't chosen.
- **Ponder completion hook.** Find out whether Ponder exposes scene completion. If not, decide between dropping the `ponder` task and contributing the hook upstream. Part of milestone 0.
- **Editor UI framework** for the web editor.
- **Desktop wrapper** for the editor app.
