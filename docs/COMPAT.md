# Mod integrations

Status: draft. This file lists how the mod works with other mods: what works with no integration code, the abstractions integrations plug into, and every planned integration.

## Layers

Most mods need no integration code. Work through these layers in order and stop at the first one that covers the case:

1. **Generic tasks and rewards.** They match on registries, tags, advancement triggers, loot predicates and loader APIs, so they cover any mod's items, blocks, entities, fluids, energy, biomes, structures and statistics. See [FORMAT.md](FORMAT.md#generic-tasks).
2. **Abstractions.** One small interface per kind of thing a mod adds: a resource, a store, a player value, a link, a hint. Supporting a mod usually means one class implementing one of these. See [Abstractions](#abstractions).
3. **Dedicated task types** for events that fire no advancement trigger, such as casting an Iron's Spells spell.
4. **The public API.** Other mods can integrate themselves; see [DESIGN.md](DESIGN.md#api).
5. **Scripting and datapacks.** KubeJS and CraftTweaker scripts can define task and reward types for anything else.

## When a mod gets a dedicated integration

A request for a dedicated integration has to name the concept that layers 1 and 2 can't express, with an example quest a pack would write. "Support for mod X" alone isn't enough. If the mod fires an advancement trigger, increments a statistic, or puts an item in the inventory when the thing happens, the generic tasks already cover it.

## Abstractions

Each abstraction exists because at least three planned integrations need it; the callers are listed with each. Integrations implement these; the core never references a specific mod.

| Abstraction | Replaces per-mod code for |
|---|---|
| [Task shapes](#task-shapes) | Progress, counting, sync, progress bars and editor forms in every task type |
| [Criterion tasks](#criterion-tasks) | Any task whose event already fires an advancement trigger |
| [Resources and stores](#resources-and-stores) | Hand-in tasks and give rewards for items, fluids, energy, XP, money and skill XP, from any container the player owns |
| [Player values](#player-values) | Stages, skill levels, balances, origins, seasons |
| [Conditions](#conditions) | Quest visibility, availability, and "only while" rules |
| [Link schemes](#link-schemes) | Clickable text that opens guides, Ponder scenes, recipes, waypoints |
| [Target hints](#target-hints) | Showing where or what a task needs, in tooltips, maps, compasses and the HUD |
| [Quest events](#quest-events) | Scripting, Discord, chat announcements |
| [Integration descriptors](#integration-descriptors) | Loading, version checks and failure isolation for every compat module |
| [Editor schema fragments](#editor-schema-fragments) | Editor forms and autocomplete for every registered type |

Two interfaces stay specific because nothing else shares their shape: `RecipeViewerBridge` (JEI, REI, EMI) and `TeamProvider` (FTB Teams, Argonauts, Open Parties and Claims).

### Task shapes

Every task type is one of four shapes. The core implements progress storage, network sync, the progress bar, the HUD line and the editor form once per shape. A task type supplies only what differs.

| Shape | Completes when | The task type supplies |
|---|---|---|
| `counter` | Matching events reach a count | An event source and a filter codec |
| `threshold` | A value reaches a target | A target now; a [player value](#player-values) with [#109](https://github.com/TJKDev1/custom-questing/issues/109) |
| `submission` | The player has or hands in an amount | A [resource type](#resources-and-stores) and a filter |
| `manual` | The player clicks it | Nothing |

`counter` tasks accept `"distinct": true`, which counts different matching things instead of events: "eat 20 different foods", "catch 10 different species". The event source supplies the key that identifies "different". A criterion task's source has none, so `distinct` counts every event.

Authors never see shapes. A file says `"type": "cobblemon:catch"`; the shape is how that type is built.

### Criterion tasks

Minecraft's advancement triggers already do event matching: each trigger has a codec for its conditions, and mods register their own triggers. The `criterion` task lets a quest listen to any registered trigger, with that trigger's own conditions:

```json
{ "id": "fish", "type": "customquesting:criterion", "trigger": "minecraft:fishing_rod_hooked", "conditions": { "item": { "items": "#minecraft:fishes" } }, "count": 5 }
```

How it works, checked against the 1.21.7 Mojang-mapped jar and again in the 1.21.1 sources:

- `SimpleCriterionTrigger.addPlayerListener(PlayerAdvancements, Listener)` is public. We add a `Listener` whose `AdvancementHolder` is a synthetic holder with an id in our namespace. That holder never enters the advancement tree.
- When the trigger fires and the conditions match, vanilla calls `Listener.run`, which calls `PlayerAdvancements.award(holder, criterion)`.
- One mixin injects at the head of `PlayerAdvancements.award`. If the holder is one of ours, it records quest progress and cancels. Vanilla advancements are untouched. Ours are told apart by the holder id's namespace and path prefix, without a map lookup.
- The mixin lives in `common`, and both loaders apply it. It hands everything to `CriterionTaskTracker`. NeoForge's `AdvancementEvent.AdvancementProgressEvent` can't replace it: it fires inside `award` only when progress is granted, which never happens for a task's advancement, and it can't cancel. Fabric API for 1.21.1 has no advancement module.

Most generic tasks become named forms of vanilla triggers with friendlier fields: `kill` is `player_killed_entity`, `fish` is `fishing_rod_hooked`. The full mapping is in [FORMAT.md](FORMAT.md#generic-tasks). Any mod that registers its own triggers works with no code, and the `editor-data` export lists every registered trigger for autocomplete.

Checked in the bytecode:

- `SimpleCriterionTrigger.trigger` returns early only when the player has no listeners for that trigger. Ours count, so a trigger fires for us even when no vanilla advancement listens to it.
- It collects matching listeners into a list before running any of them. Removing a listener while a quest completes is safe; vanilla relies on the same thing.
- Each event tests every listener the player has on that trigger. Cost grows with listeners, not with quests in the book.
- Only two places clear listeners: `PlayerAdvancements.reload`, which runs on `/reload`, and `PlayerList.remove`, which runs when a player leaves.

What follows from that:

- **Listen only on the frontier.** Register listeners for the tasks of quests that are available and incomplete. Add them when a quest becomes available and remove them when it completes. A book of 2,000 quests then has tens of listeners per player, not thousands.
- **Re-register on load.** The same mixin injects at the tail of `PlayerAdvancements.registerListeners(ServerAdvancementManager)` and re-adds the frontier for that player. `load` calls it from the constructor, which runs on join, and from `reload`, which runs on `/reload` after removing every listener. An injection at the head of `stopListening`, which runs on leaving and on `/reload`, drops the player's `PlayerAdvancements`, so a task started while none are registered waits for the next `registerListeners`.
- **One holder per task.** `Listener` is a record compared by value, so each task gets its own synthetic holder id, `customquesting:task/<quest namespace>/<quest path>/<task id>`, using the task's stable [id](FORMAT.md#data-model).
- **One listener per member.** Each online member of a team listens on their own `PlayerAdvancements`, and an event adds once to the team's count through the `counter` [shape](#task-shapes). `award` doesn't say which player fired the trigger. On Fabric, Fabric API keeps the owner as the player of the `PlayerAdvancements` a fake player with the owner's UUID shares, so a mixin at the head and return of `SimpleCriterionTrigger.trigger` records the player that fired it, and a fake player counts only for tasks with `automation`. NeoForge gives a fake player its own `PlayerAdvancements`, with no task listeners, so the mixin at the head tests the started tasks of the online player with the fake player's UUID against the event itself. An event from a trigger that doesn't extend `SimpleCriterionTrigger` counts as the owner's on Fabric, and a NeoForge fake player's doesn't count.

### Proving it

Milestone 0 tested the mechanism on both loaders in #6. It's kept as designed. `craft` is the only generic task built on a trigger that falls back, because no trigger counts crafted items; see [FORMAT.md](FORMAT.md#generic-tasks).

| Step | What ran | Result |
|---|---|---|
| 1. Each generic task | `GenericTaskGameTests`: one GameTest per trigger, through the game's own code | Every trigger fires as expected on both loaders, except `recipe_crafted` for `craft`. `block` uses `any_block_use` for right-clicks. The findings are in [FORMAT.md](FORMAT.md#generic-tasks) |
| 2. Lifecycle | `CriterionTaskGameTests`: trigger, then `/reload`, death and respawn, a dimension change, or leaving and rejoining, then trigger again | Each trigger counts once. `PlayerAdvancements` outlives death and dimension changes, and the `registerListeners` injection covers the rest |
| 3. Coexistence | A task and `minecraft:husbandry/root` on `consume_item`, then one event | Both complete, and the saved advancements hold nothing from the task |
| 4. Cost | `CriterionTaskBenchmark` in JMH, and a GameTest probe that timed full dispatch | Below |
| 5. Modded triggers | `scripts/scan_criterion_triggers.py` on the mods in [Integrations](#integrations) | Below |

Without the cancel in step 3, vanilla's `award` would still neither save nor send anything for a task. The synthetic advancement has no requirements, so `grantProgress` fails. The cancel keeps an empty `AdvancementProgress` per task out of the player's progress map.

**Cost.** Measured on Windows 11 with Temurin 21.0.10. The task listeners wait for different items on `inventory_changed`, and the event matches one of them. In a second JMH run, the listener loop differed from the column below by up to 15%.

| Task listeners | Listener loop, JMH `dispatch` | Full dispatch, NeoForge | Full dispatch, Fabric |
|---|---|---|---|
| 0 | | 17.2 µs | 14.7 µs |
| 10 | 77 ns | 17.8 µs | 15.0 µs |
| 100 | 0.59 µs | 19.1 µs | 15.8 µs |
| 1,000 | 9.9 µs | 31.1 µs | 26.7 µs |

- Full dispatch is `CriteriaTriggers.INVENTORY_CHANGED.trigger` on a GameTest server, averaged over 1,000,000 calls after 200,000 warm-up calls. Most of it is vanilla's own. A new player already has 1,420 advancement criteria listening on `inventory_changed`, most of them recipe unlocks, and vanilla allocates about 4.8 KB per event.
- `CriterionTaskTracker.award` took 6 to 19 ns for a task and 2 to 5 ns for a vanilla advancement across the two JMH runs, with 0 bytes allocated. Called through the mixin on a GameTest server, it took 6 to 9 ns and allocated 0 bytes, so the JIT removes the `CallbackInfoReturnable` that the cancellable injection creates. Since tasks count on team progress, `award` adds to the team's count through `QuestStates`. On 2026-12-10 it took 81 to 125 ns for a task and 3 to 4 ns for a vanilla advancement, still with 0 bytes allocated. On the same machine in the same session, the earlier code took 33 to 77 ns and 7 to 19 ns. `triggerFake`, the head of a trigger call from a NeoForge fake player whose owner has 10, 100 or 1,000 started tasks with one matching, took 0.11, 0.65 and 7.8 µs, with 0 bytes allocated.
- The JMH loop allocates 40 B per event at 100 listeners and 96 B at 1,000, in the parts copied from vanilla: iterating the `HashSet` and testing the item predicates. `award` on its own allocates nothing. In six later runs the loop allocated 0 or 40 B at 10 and 100 listeners, and 64 to 96 B at 1,000, depending on what the JIT removed in each fork, so the [allocation check](../CONTRIBUTING.md#allocation-check) leaves it out.
- Step 4 passes. 100 listeners add 1.9 µs per event on NeoForge, so 20 players fit in 5% of a tick at up to 65 such events per player per tick. The 0.25 ms server tick budget in [DESIGN.md](DESIGN.md#budgets) allows 6 per player per tick, with all 100 listeners on one trigger. No filtering by condition is needed.

**Modded triggers.** On 2026-12-07 the script, given the Minecraft jar for each loader's names so it could follow parents into vanilla classes, read the 1.21.1 jars on Modrinth of every mod in [Integrations](#integrations) that publishes there, with their required dependencies: 52 projects for NeoForge and 37 for Fabric. FTB Teams isn't on Modrinth. Argonauts is there as Odyssey Allies, with no build tagged 1.21.1. Ponder ships inside Create.

- It found 17 trigger classes in the NeoForge jars and 8 in the Fabric jars. All but four extend `SimpleCriterionTrigger`.
- The four are `CriterionTriggerBase` and `SimpleCreateTrigger` in Create 6.0.10, and Numismatics 1.1.0's copies of both. Read with `javap`: `CriterionTriggerBase` keeps a set of listeners per `PlayerAdvancements`, collects the matching ones into a list, then calls `Listener.run` on each. Tasks work with them.
- AE2 19.2.20 and Ars Nouveau 5.14.0 register instances of vanilla's `PlayerTrigger` under their own ids, so they add no trigger class.

### Resources and stores

A **resource type** is a kind of thing that has an amount: item, fluid, energy, XP, or one an integration adds, such as Lightman's Currency money or Pufferfish's Skills XP. It has a filter codec, an amount unit and a renderer.

A **store** holds a resource type for a player: the inventory, accessory slots, a carried backpack, a storage network linked to the player, a bank account. A store can count, extract and insert, each with a simulate flag. The core has two: `inventory`, the main inventory, armor and offhand, which are the slots `inventory_changed` reads, and the XP levels that `xp` tasks use. Integrations can add stores once the first one needs to.

`submission` tasks and give rewards are written once against these. A task lists which stores to take from, in order:

```json
{ "id": "diamonds", "type": "customquesting:item", "item": { "id": "minecraft:diamond" }, "count": 64, "from": ["inventory", "accessories", "backpacks", "networks"] }
```

Hand-ins simulate the extraction across every listed store first, then commit only if the full amount is there. Everything runs on the server thread, so nothing changes between the two steps.

On NeoForge, the fluid and energy stores wrap capabilities. On Fabric, they wrap Fabric's Transfer API and Team Reborn Energy, a separate library most Fabric tech mods use.

**Linked network stores.** AE2, Refined Storage and Tom's Simple Storage share one pattern: a carried item stores a dimension and position, the block there leads to a network, and the network is reachable only in range and while the chunk is loaded. One base class does the shared part. It finds linked items with our own inventory and accessory search, so it covers Curios, Accessories and Trinkets even where the storage mod doesn't. It reads the position, checks the chunk is loaded, never force-loads it, and asks the mod for the range check and the network. Each mod's class adds only those last two steps and the count and extract calls.

A store that can't simulate, like Tom's, declares it. Hand-ins take from such stores last and put back anything taken if the full amount isn't there. The contract tests check the put-back path.

Callers: Curios, Accessories, Trinkets, Sophisticated Backpacks, Traveler's Backpack, AE2, Refined Storage, Tom's Simple Storage, Lightman's Currency, Numismatics, Pufferfish's Skills, Project MMO.

### Player values

A player value is a number, a boolean or an id that belongs to a player, read through a codec'd key: `astages:stage/nether`, `pufferfish_skills:level/combat`, `serene_seasons:season`. A value can notify on change; values that can't are polled once a second, and only while a quest that reads them is visible. Writable values also work as rewards (`set`, `add`).

Callers: AStages, KubeJS stages, Pufferfish's Skills, Project MMO, Origins, Serene Seasons, Lightman's Currency balance.

### Conditions

One condition type is used everywhere a rule applies: quest visibility, quest availability, task "only while", and reward gating.

| Condition | True when |
|---|---|
| `all`, `any`, `not` | Combines other conditions |
| `quest` | A quest is complete |
| `value` | A [player value](#player-values) compares true against a constant |
| `predicate` | A vanilla predicate file passes for the player, evaluated the way `/execute if predicate` does |

`predicate` gives weather, time, position, entity state and any condition type a mod registers for loot tables, with no code from us.

### Link schemes

Text tags all go through one registry: `<link:scheme:payload>`. `<item:...>`, `<ponder:...>` and `<quest:...>` are short forms. A scheme parses its payload, says whether its mod is present, renders the chip, opens the target on click, and lists entries for editor autocomplete. If the scheme's mod is missing, the tag renders as plain text and operators see a warning. The Ponder payload is in [Ponder links](#ponder-links).

Callers: Ponder, Patchouli, GuideME, Modonomicon, Lavender, recipe viewers, quests, map waypoints.

### Target hints

A task can describe what it needs as hints: a block, entity or item type, a position, a structure, a biome. Hint consumers show them. N task types and M display mods need N + M pieces of code instead of N times M.

Consumers: Jade and WTHIT (a quest line on the matching block or entity), JourneyMap and Xaero's maps (a waypoint for pinned quests), Explorer's Compass (point at a structure), the HUD tracker.

### Quest events

The core publishes quest started, task progress, quest completed, reward claimed and quest reset to one event stream on the server. Consumers subscribe to it.

Consumers: KubeJS, CraftTweaker, Simple Discord Link, chat announcements, toasts.

### Integration descriptors

Each module in `compat/<modid>/` has one descriptor: the resource `customquesting/integrations/<modid>.properties`, and the class it names, which implements `Integration`. The resource holds `class`, `minVersion` and `maxVersion`. The range runs from `minVersion`, inclusive, to `maxVersion`, exclusive, in the loader's own version order: Maven's on NeoForge and Fabric Loader's on Fabric. No code names the class.

The core loads a descriptor class only when the mod is present and its version is in range. On startup it looks for the resource for each loaded mod and checks the range before it loads the class. If the version is outside the range, the core logs a warning and skips the module. If loading the class or `register` throws, the core logs it and disables that one module; the game keeps running.

`Integration` has no side yet. The JEI module, which is client-only, adds it. `register` takes no registrar yet, because the one abstraction that exists, `TeamProvider`, is registered through `TeamChanges.useModProvider` with the team mod's id. `TeamChanges` decides which installed team mod is active; see [DESIGN.md](DESIGN.md#progress-and-teams).

The descriptors are the source of truth for the integration tables below. A test fails if a descriptor's mod id isn't in backticks in the first cell of a table row in this file. An optional library that one loader calls has no descriptor; see [DESIGN.md](DESIGN.md#mod-integrations).

### Editor schema fragments

Every registered type ships a JSON Schema fragment at `assets/<namespace>/customquesting/schema/<kind>/<type>.json`, where `<kind>` is `task` or `reward`. Task and reward types share names such as `item`, so they need a folder each. The mod's own fragments are in `format/schema/task/` and `format/schema/reward/`. The build copies those folders and `defs.json`, which the fragments and `defs.json` refer to each other through, into the jar's `schema/` folder, so the relative refs resolve there as they do in the source tree. It copies `book.json`, `chapter.json` and `quest.json` there too, because the mod reads [canonical](FORMAT.md#canonical-form) key order and defaults from them. Fields that need autocomplete name a list, such as `"x-cq-list": "cobblemon:species"`, and the integration supplies that list to the `editor-data` export. A test checks that every registered type has a fragment, and that its fixtures pass both the Java codec and the schema.

### Contract tests

Each abstraction has an abstract GameTest suite. An integration extends it and passes the same tests as the built-in implementations. For example, a store must not change when extraction is simulated, and must count what it extracts.

`TeamProviderGameTests` is the suite for `TeamProvider`. A subclass changes teams through its mod, and the tests check the progress that the integration moved. Each loader has a GameTest run for each team mod, with only that mod installed; the other runs have no team mod.

## Covered by generic tasks

These mods were checked against layer 1 and need no integration code. They're listed so nobody writes one. [FAKE_PLAYERS.md](FAKE_PLAYERS.md) says whose `automation` tasks their machines count for.

| Mod | Covered by |
|---|---|
| Mekanism, Immersive Engineering, Modern Industrialization, Ender IO, Powah, Industrial Foregoing, Oritech | `item`, `fluid`, `energy`, `block`, `observe` |
| Mystical Agriculture, Productive Bees | `item`, `block`, `craft` |
| Farmer's Delight and its add-ons | `use` with `distinct`, `block`, `craft` |
| Tide, Aquaculture | `fish` |
| Create Enchantment Industry | `enchant`, `fluid` |
| Easy Villagers | `trade` |
| Cataclysm, Mowzie's Mobs, Bosses of Mass Destruction | `kill` |
| Twilight Forest, The Aether, Dungeons and Taverns, structure and biome mods | `location`, `kill`, `advancement` |
| Tough As Nails, Cold Sweat | `stat`, `advancement`, `predicate` conditions |
| Create's processing (pressing, mixing, sequenced assembly) | `item`; processing isn't a player craft, so `craft` doesn't fire |
| Waystones | `block` (right-click a waystone) |
| Supplementaries, Better Combat, Epic Fight | Their items, blocks and entities work like any other mod's |

## Integrations

Loaders are the ones with a Minecraft 1.21.1 build on Modrinth, checked 2026-12-06, unless the row names where the mod publishes.

### Tier 1: Stable 1.0

| Mod | Loaders | Integration |
|---|---|---|
| JEI | NeoForge, Fabric | `RecipeViewerBridge` |
| REI | NeoForge, Fabric | `RecipeViewerBridge` |
| EMI | NeoForge, Fabric | `RecipeViewerBridge` |
| Ponder | NeoForge, inside Create 6. Fabric only inside another mod | Link scheme; "hold to ponder" on items in the book; no `ponder` task in Stable 1.0. See [Ponder](#ponder) |
| Patchouli | NeoForge, Fabric | Link scheme |
| GuideME | NeoForge | Link scheme |
| Modonomicon | NeoForge, Fabric | Link scheme; `guide_read` counter task, because Modonomicon tracks read entries; a Modonomicon unlock condition that checks quest completion |
| Lavender | Fabric | Link scheme |
| FTB Teams (`ftbteams`) | NeoForge, Fabric, from FTB's Maven and CurseForge | `TeamProvider` |
| Argonauts (`argonauts`), now named Odyssey Allies | NeoForge, Fabric, from Team Resourceful's Maven and from Modrinth, where its 2.0.0 build is tagged 1.21 | `TeamProvider` (guilds) |
| Open Parties and Claims (`openpartiesandclaims`) | NeoForge, Fabric, from Modrinth's Maven | `TeamProvider` (parties). The mod has no event for party changes, so a mixin on its `PartyManager` reports them |
| KubeJS | NeoForge | Quest events, functions to complete and reset quests, KubeJS stages as a player value |
| AStages | NeoForge | Player value (stages), writable |

### Tier 2: experimental, first

| Mod | Loaders | Integration |
|---|---|---|
| KubeJS | NeoForge | Script-defined task types, resource types, values and conditions. Events and stages are tier 1 |
| CraftTweaker | NeoForge, Fabric | Quest events; script-defined types |
| Curios | NeoForge | Item store |
| Accessories | NeoForge, Fabric | Item store |
| Trinkets | Fabric | Item store |
| Jade | NeoForge, Fabric | Hint consumer |
| WTHIT | NeoForge, Fabric | Hint consumer |

### Tier 3: experimental, later

| Mod | Loaders | Integration |
|---|---|---|
| Create | NeoForge | `craft` also counts mechanical crafting; counter task for riding a train between two named stations |
| Cobblemon | NeoForge, Fabric | Counter tasks: catch, defeat, evolve, Pokédex entry, filtered by species, type or shiny, with `distinct` keyed on species. Reward: a Pokémon from a spec string. Check first which of these Cobblemon already exposes as advancement triggers |
| Iron's Spells 'n Spellbooks | NeoForge | Counter task: cast a spell, filtered by spell, school and minimum level |
| Ars Nouveau | NeoForge | Player value: known glyphs |
| Apotheosis | NeoForge | Item filter fields for rarity, gems and affixes |
| Pufferfish's Skills | NeoForge, Fabric | Player value (skill levels); resource type (skill XP) |
| Project MMO | NeoForge | Player value (skill levels); resource type (skill XP) |
| Origins | Fabric | Player value (origin) |
| Serene Seasons | NeoForge, Fabric | Player value (season) |
| Lightman's Currency | NeoForge | Resource type (money); stores for wallet and bank |
| Numismatics | NeoForge | Resource type (money); store for bank account |
| Sophisticated Backpacks | NeoForge | Item store |
| Traveler's Backpack | NeoForge, Fabric | Item store |
| AE2 | NeoForge | Linked network store. Feasible, checked on 19.2.20: count and extract through the public `MEStorage` with simulate; range, online and power checks through the public `IWirelessAccessPoint`. Reading the terminal's link uses internal classes. No permission system in this version |
| Refined Storage | NeoForge, Fabric | Linked network store. Feasible, checked on 2.0.9, mostly through public API: `NetworkItemHelper.createContext` then `resolveNetwork()` for range, `SecurityHelper.isAllowed` for the extract permission, `StorageNetworkComponent.extract` with simulate |
| Tom's Simple Storage | NeoForge, Fabric | Linked network store, advanced wireless terminal only; the basic one stores no link. Checked on 2.4.2: `StorageTerminalBlockEntity.canInteractWith` does the range checks. No simulate, and the item list refreshes a tick late, so the store counts from the list, pulls, and refunds any shortfall. All internal classes |
| JourneyMap | NeoForge, Fabric | Hint consumer; link scheme for waypoints |
| Xaero's Minimap, Xaero's World Map | NeoForge, Fabric | Hint consumer; link scheme for waypoints |
| Explorer's Compass | NeoForge, Fabric | Hint consumer for structure hints |
| Simple Discord Link | NeoForge, Fabric | Quest event consumer that posts completions to a channel |
| Mod Menu | Fabric | Config screen entry. NeoForge has one built in |

Each tier-3 row needs a check of the mod's API for the pinned version before work starts. The descriptions above are what we want; the mod may not expose all of it.

## Ponder

Checked on 2026-12-06 against the `mc1.21.1/dev` branch of [Creators-of-Create/Ponder](https://github.com/Creators-of-Create/Ponder) at commit `43a97d7`, and with `javap` on the published `ponder-neoforge` jars 1.0.82 and 1.0.92. Every class and method named below has the same public signature in both jars.

### Versions and distribution

| Fact | Value |
|---|---|
| Artifacts | `net.createmod.ponder:ponder-common`, `ponder-neoforge` and `ponder-fabric` on `https://maven.createmod.net`, versioned `1.0.N+mc1.21.1`. The newest is 1.0.92, published 2026-11-14 |
| Mod | Id `ponder`, MIT license. Requires Flywheel `[1.0.0,2.0)`. The NeoForge build requires NeoForge 21.1.206 or later |
| Create 6.0.10 | The newest release on Modrinth. Bundles `ponder-neoforge` 1.0.82 as jar-in-jar, with the range `[1.0.82+mc1.21.1,)`. Create's `mc1.21.1/dev` branch, version 6.0.11, bundles 1.0.92 |
| Standalone | Not published as its own project on Modrinth or CurseForge. Players get Ponder inside a mod that bundles it |
| Fabric | `ponder-fabric` is on Maven, but Create has no Fabric build for 1.21.1. The newest Create Fabric release on Modrinth, 6.0.8.1, is for 1.20.1 |

Compiling against `ponder-common` 1.0.82, the oldest version Create 6.0.10 accepts, covers every Create 6.0.10 install.

### Scene completion

Ponder has no event, callback or API method that reports a finished scene. `PonderScene.isFinished()` turns true when the scene's instruction schedule is empty, or when the scene reaches the instruction that `SceneBuilder.markAsFinished()` adds. Its Javadoc says this only makes the "next scene" button flash, and `PonderUI` is the only reader.

The state is readable through public methods, so a `ponder` task would need no upstream change. On each client tick, if `Minecraft.screen` is a `PonderUI`, the client would read `getActiveScene()`, then `getId()`, `isFinished()`, `getCurrentTime()` and `getTotalTime()` on that scene. When a scene went from unfinished to finished, the client would send its id to the server.

What limits the task:

- Clicking the end of the progress bar calls `PonderUI.seekToTime(getTotalTime())`, which ticks the scene to the end at once and sets it finished. `isFinished()` can't tell watching from skipping. Otherwise a scene advances at most one tick per client tick, so a jump of more than one in `getCurrentTime()` between two client ticks is a seek.
- Completion is known only on the client, so a modified client can complete a `ponder` task. The scene registry is client-side as well: `PonderCommand` passes the id of `/ponder <id>` to the client unchecked, and the server can't validate a scene id.

Stable 1.0 has no `ponder` task: every other task is checked on the server, and this one would trust the client ([issue #219](https://github.com/TJKDev1/custom-questing/issues/219)). Ponder stays a link scheme.

If we later want an event instead of polling, the smallest upstream change is a static callback list on `PonderUI`, shaped like the existing `PonderTooltipHandler.registerHoveredPonderStackCallback`, that `PonderUI.tick()` calls the first time the active scene reports `isFinished()`.

### Ponder links

| Tag | Opens |
|---|---|
| `<ponder:id>` | Every scene of item `id`, from the first, as hold to ponder does |
| `<ponder:id scene=id>` | Only the named scene of item `id` |

Both ids are full resource locations. A scene id's namespace is the mod that registered the scene, and its path is the first argument of `SceneBuilder.title`. The `scene=` attribute follows `<image:path width=N>` in [FORMAT.md](FORMAT.md#quest-text), and naming it avoids a separator between two ids that both contain a colon.

How each form opens, using `PonderIndex.getSceneAccess()`, which returns the `SceneRegistryAccess`:

- `<ponder:id>` opens `PonderUI.of(ResourceLocation)` with `ScreenOpener.transitionTo`, the way hold to ponder opens `PonderUI.of(stack)`.
- `<ponder:id scene=id>` opens a `PonderUI` subclass. Scene ids are set while a scene's storyboard runs, so only compiled scenes carry them. The subclass calls `compile(ResourceLocation)` for the item, keeps the scene whose `getId()` matches, and passes that one scene to the protected constructor `PonderUI(List<PonderScene>)`.

When the target is missing:

- **Item with no scenes.** The `PonderUI` constructor reads `scenes.get(0)` before it checks for an empty list, so `PonderUI.of` throws for such an item. The scheme checks `doScenesExistForId(ResourceLocation)` before rendering. If it returns false, the tag renders as plain text and operators see a warning, as for a missing mod.
- **Scene id that matches no scene.** The client can tell only by compiling the item's scenes, which loads each scene's schematic, so it checks on click instead of while rendering. If no scene matches, it opens every scene of the item and logs a warning. The web editor flags the tag before that, from the scene ids in `editor-data`.

### Hold to ponder

`PonderTooltipHandler.addToTooltip(List<Component>, ItemStack)` inserts the line "Hold [W] to Ponder" (key `ponder.ui.hold_to_ponder`) as the second tooltip line of any item that has scenes. Ponder calls it from NeoForge's `ItemTooltipEvent` and from Fabric API's `ItemTooltipCallback`. Both fire at the end of `ItemStack.getTooltipLines`.

That call also advances the hold. `PonderTooltipHandler.tick()` runs each client tick but only marks a tick as due, and the next `addToTooltip` does the work. It reads the key with `InputConstants.isKeyDown`, not from key events, so it works in any open screen. When the hold completes, it opens `PonderUI.of(stack)` with `ScreenOpener.transitionTo`.

The tooltip border color comes from `PonderTooltipHandler.handleTooltipColor(ItemStack)`, which compares the stack by identity with the one last passed to `addToTooltip`. NeoForge applies the color through `RenderTooltipEvent.Color`, which only knows the stack when the tooltip is drawn with `GuiGraphics.renderTooltip(Font, ItemStack, int, int)`. Fabric applies it with mixins on that same method and on `AbstractContainerScreen.renderTooltip`.

The prompt works on items in our screen if the screen:

- draws item tooltips with `GuiGraphics.renderTooltip(Font, ItemStack, int, int)`,
- keeps one `ItemStack` instance per displayed item instead of copying it each frame,
- builds the tooltip lines every frame instead of caching them, because the hold only advances inside `addToTooltip`.

Ponder doesn't check for a focused text field. Holding W while typing in the book's search box, with the mouse over an item that has scenes, opens Ponder.

From Ponder, the back button and Backspace return to our screen through `ScreenOpener`'s history. Escape closes both.

## Coverage report

A pack is a list of mods, so supporting a pack means covering its mods. `/customquesting coverage` lists every loaded mod and how quests can use it:

| Column | Source |
|---|---|
| Dedicated integration | The [integration descriptors](#integration-descriptors), including ones skipped because the mod's version is out of range |
| Advancement triggers | Registered triggers in the mod's namespace, usable by `criterion` tasks |
| Content | Count of the mod's items, blocks, entities, fluids, biomes and structures, usable by generic tasks |
| Statistics and loot conditions | Registered in the mod's namespace, usable by `stat` tasks and `predicate` conditions |
| Nothing found | Mods that register none of the above, usually libraries or client-only mods |

The command prints a summary in chat and writes the full report to `editor-data/coverage.json`, so the web editor can show it. A pack author sees which mods need a script, and we see which integrations are worth building next.

## Importers

Importers convert another quest mod's files into our format. They run in game, because old item NBT has to be converted to data components against the live registries.

| Source | Command | Notes |
|---|---|---|
| FTB Quests | `/customquesting import ftbquests` | SNBT files. Tasks and rewards with no equivalent become `checkmark` tasks and `command` rewards with a warning |
| Heracles | `/customquesting import heracles` | JSON files |
| Better Questing | `/customquesting import betterquesting` | For packs updating from 1.12.2. Item ids from before 1.13 need a mapping table |

Each importer writes a report listing every task or reward it couldn't convert exactly.

The FTB Quests importer reads `config/ftbquests/quests/` and writes the book into the `ftbquests` namespace of the pack folder. It stops if `data/ftbquests/customquesting/` already exists there, so it never overwrites files. It writes a book for the chapter groups only into a pack without one, and points the imported chapters at it. The report goes to `config/customquesting/import/ftbquests.txt`. It converts:

| FTB Quests | Ours |
|---|---|
| Chapter file name, title, subtitle, icon, group and `order_index` | Chapter id, `title`, `description`, `icon`, `group` and `order` |
| Quest title, subtitle, description, icon, `optional`, `x`, `y`, `size`, and the shapes `circle`, `square`, `rsquare`, `diamond` and `hexagon` | The id's last segment, lowercase with `_`, `title`, `subtitle`, `description`, `icon`, `optional`, `position`, `size` and `shape` |
| `dependencies` with `dependency_requirement` and `min_required_dependencies`, `invisible`, and `hide_until_deps_complete` | `dependencies`, `any` or `count`, and `secret` and `hidden` visibility |

Text comes from the fallback locale's lang file, with `&l`, `&o`, `&r` and `{image:...}` turned into `**bold**`, `*italic*` and `<image:...>`. The report lists:

- Files and fields it skips: other lang files, chapter groups when the pack already has a book, quest links, chapter images, unknown shapes, icon components, icons that aren't items, `hide_until_deps_visible`, `invisible_until_tasks`, any other field that holds a value, and each quest's task and reward count until [#231](https://github.com/TJKDev1/custom-questing/issues/231) converts them
- Dependencies it changes: dependencies on chapters or on missing quests, `_started` requirements, and a `min_required_dependencies` above the converted dependency count
- Text it changes: missing titles, colors and other `&` codes, bold or italic that changes with no space between, lines that become list items, page breaks, links, translation keys, raw JSON text, and images it drops or keeps only the width of

## Adding an integration

1. Check whether a generic task, a criterion task, or a `predicate` condition covers it. If so, add the mod to [Covered by generic tasks](#covered-by-generic-tasks) instead.
2. Find the abstraction it fits. If none fits and fewer than three planned integrations would share a new one, write a dedicated task type instead of a new abstraction.
3. Add a row to the right tier with the mod's loaders on the pinned version.
4. Copy `compat/examplemod/` to `compat/<modid>/` and include it in `settings.gradle.kts`. Put the mod's API on `compileOnly` in place of the `examplemod` source set, and add the mod's packages to `MOD_PACKAGES` in `BoundaryRules`.
5. Write the descriptor and code, extend the contract tests for each abstraction it implements, and ship schema fragments for any new types.
6. Add the module's sources to both loader builds the way `common-exp`'s are added, with the mod's API on each loader's compile classpath.
7. Add a GameTest that runs with the mod installed and one that runs without it.

`compat/examplemod/` is the template, and the build's tests run against it. Its mod is a stand-in in the module's own `examplemod` source set, and neither loader's jar includes the module:

| Mod | Loaders | Integration |
|---|---|---|
| Example mod (`examplemod`) | Neither | None; the tests use it |
