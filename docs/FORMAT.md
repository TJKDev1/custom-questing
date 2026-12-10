# File format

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

## Item filters

Tasks match items with our own filter, defined in the schema so the web editor can validate it and build forms for it:

| Field | Matches |
|---|---|
| `id` | One item |
| `tag` | Any item in a tag |
| `components` | Items whose data components include these values |
| `predicate` | A raw vanilla `ItemPredicate`, for cases the fields above can't express |

A filter sets `id` or `tag`, never both, and can leave out both only when it sets `predicate`. An item matches when it matches every field the filter sets. `components` values and `predicate` use Mojang's codecs, which have no JSON Schema and change between Minecraft versions. The web editor shows them as raw JSON. The game validates them on load, and through live sync while editing.

## Canonical form

Every file has one canonical serialization: two-space indent, keys in schema order, default values omitted, trailing newline. Arrays and objects put each element on its own line, as `JSON.stringify(value, null, 2)` writes them. Both editors write canonical form, so saving an unchanged quest produces no diff. Both implementations test against the same files in `format/fixtures/canonical/`, a pack that uses every schema field and every task and reward type.

Schema order is the order in which the schema first names a key. The schema is read through `$ref` first, then `properties`, then the members of `allOf`, `anyOf` and `oneOf`, then the `then` of each `if` that matches. A task therefore starts with `id` and `type`, then its type's own fields, then `count`, `distinct` and `automation`. Keys the schema doesn't name, such as those inside `components` or `predicate`, keep the order they were written in. The web editor is the exception for keys that look like array indices, such as `"1"`: JavaScript objects put those first, in ascending order. No schema field is named that way.

Numbers are written as JavaScript's `Number::toString` writes them: plain digits from 1e-6 up to below 1e21, exponent form outside. The web editor keeps every digit of a whole number, also past 2^53. A number with more digits than its field's type holds can write back differently in the two editors. The mod reads it as the type its codec decodes, such as a float inside `components`, and writes that value's digits. The web editor rounds a decimal to the nearest double.

Files are written to a temporary file and renamed over the original, so a crash never leaves half a quest on disk.

## Versions

A book file carries `"format": 1`, and every chapter file also carries `format`. When the format changes incompatibly, the number goes up and the change ships with a migration and a fixture for the old version. The mod migrates old files in memory.

The editors write the format the book declares, never a newer one, so the hosted editor can't upgrade a pack past what its installed mod reads. Upgrading is a separate action the author asks for, and the editor shows which mod version it needs.

### Item data

`format` covers our own fields. Item data follows Minecraft's version instead: item ids, filter and reward `components`, `predicate` and `criterion` task `conditions`. The move to 26.x adds `data_version` to the book, the Minecraft data version (`SharedConstants.WORLD_VERSION`) its item data was written for. A book without it holds 1.21.1 data, data version 3955, so a book written by hand for 26.x sets it. The upgrade action sets it to the running game's, and a plain save keeps it. The editors and live sync refuse item data for a book whose `data_version` is older than the game's until the author upgrades it, so a book never mixes item data from two versions.

If the book's `data_version` is older than the game's, the mod upgrades item data in memory with the data fixers Minecraft runs on old worlds, from `DataFixers.getDataFixer()`:

| Value | Fixer type |
|---|---|
| Item filter with `id` and `components`, and item reward `item` | `References.ITEM_STACK`, with the `id`. The fixers for bucket, spawn egg and ominous banner components need it |
| Item filter with `components` and no `id` | `References.DATA_COMPONENTS` |
| Every other item id: filter `id` without `components`, `icon`, and `<item:id>` in quest text | `References.ITEM_NAME` |

The fixers run on `JsonOps`. Converting to NBT and back breaks booleans: NBT stores `true` as `1`, and 26.1.2's codecs reject it. Fixer output loads but isn't in canonical form, since new keys come last and floats come out as `5.0`. The mod's writer puts it back in canonical form.

Our own migrations handle what the fixers don't:

- `predicate` and `criterion` task `conditions`. Minecraft has no fixer type for predicates or advancements, since it never upgrades datapack JSON. 26.1.2's `ItemPredicate.CODEC` rejects a 1.21.1 predicate whose `components` hold a removed component or an integer `custom_model_data`, and an `items` id Mojang renamed.
- Tag ids, mod item ids and mod components. Mojang's schema doesn't know them, so they pass through unchanged.
- Fixer results that change what a filter matches, as the last column of the table below says for each.
- Defaults Mojang changed. A 26.1.2 honey bottle has `"can_always_eat": true`, so a filter copied from a 1.21.1 honey bottle no longer matches. Nothing rewrites these.

26.1.2's fixers from data version 3955 give these results. Each 1.21.1 value went through `ITEM_STACK` with its `id`, through `DATA_COMPONENTS`, and through `ITEM_STACK` without an `id`, as for a `tag` filter. The three outputs match except where the row says so. Every output loads under 26.1.2's `DataComponentPatch.CODEC`.

| 1.21.1 value | Fixer output | In a filter |
|---|---|---|
| The canonical fixtures' `damage` and `enchantment_glint_override` | Unchanged | Same meaning |
| `fire_resistant: {}` | `damage_resistant: {"types": "#minecraft:is_fire"}` | Same meaning |
| `hide_tooltip: {}` | `tooltip_display: {"hide_tooltip": true, "hidden_components": []}` | Accepted. An item that also hides a component has a longer `hidden_components` list and no longer matches |
| `show_in_tooltip: false` in any of the 9 components | The value without the field, plus `tooltip_display` hiding that component | Accepted, with the same limit as `hide_tooltip` |
| `hide_additional_tooltip: {}` | Removed | The migration logs a warning. The fix hides those of 17 listed components, such as `potion_contents`, that the map holds. A filter lists none of them, so it matches more items |
| `attribute_modifiers` with type `minecraft:generic.attack_damage` | A list, with type `minecraft:attack_damage` | Same meaning |
| `food` with `eat_seconds`, `effects` and `using_converts_to` | `food` with `nutrition` and `saturation`, plus `consumable` and `use_remainder` | The migration drops the added `consumable`. Kept, it matches only items that eat: bread, dried kelp and mushroom stew, but not a honey bottle, which drinks. `use_remainder` carries `using_converts_to` and keeps its meaning |
| `custom_model_data: 5` | `{"floats": [5.0]}` | Same meaning |
| `lock: "Secret"` | `{"components": {"minecraft:custom_name": "\"Secret\""}}` | The migration removes the quotes. Kept, only a key named `"Secret"` with the quotes opens it. Old worlds get the same result |
| `lock: ""` | Removed | Same meaning |
| `custom_name` and `lore` as JSON strings | Text components | Same meaning |
| `bucket_entity_data: {"Variant": 2}` on `axolotl_bucket` | With the `id`: `axolotl/variant: "gold"`, and an empty `bucket_entity_data`. Without: unchanged | Same meaning with the `id`. Without it, the migration logs a warning |
| `item_name` of an ominous banner, `rarity: "common"` | With the `id`: `rarity: "uncommon"`. Without: unchanged | Same meaning with the `id`. Without it, the migration logs a warning |
| `minecraft:chain`, as an id or inside `container` | `minecraft:iron_chain` | Same meaning |

Every component the fixers add replaces data the map already held: `damage_resistant`, `tooltip_display`, `consumable`, `use_remainder`, `axolotl/variant` and the ominous banner's `rarity`. A fixer never adds a component the map gave no data for. A filter with `damage` and `custom_model_data` comes out with those two.

The scale fixture has 14,142 item filters and rewards. If each one held an outdated `components` map, the fixers took 3.5 to 4.3 s on a desktop with Java 25, after `DataFixers.optimize` spent 1.7 s. A full datapack load, at server start or `/reload`, pays that for an outdated book until the author upgrades it. A [quest-only reload](DESIGN.md#reloading) reads only changed files, and the editors don't change an outdated book, so it stays inside its 1 s [budget](DESIGN.md#budgets). Running the 14,142 ids alone through `ITEM_NAME` took 12 to 18 ms.

## Bad data

A broken quest file never blocks the rest of the book and never stops a server from starting. The loader logs the file, the JSON path and the reason, then skips that quest. Quests that depend on a skipped quest stay locked. Operators see an error node at the quest's position and a warning on each dependent; players see nothing.

After decoding, the mod links the quests by id:

| Case | Result | Reason |
|---|---|---|
| The quest's chapter has no chapter file | The quest is skipped | `unknown_chapter` |
| A dependency names no quest | Warning on the dependent | `unknown_dependency` |
| A dependency names a skipped quest | Warning on the dependent | `skipped_dependency` |
| Quests depend on each other in a cycle that no other dependency opens | Error on every quest in the cycle, naming them all | `dependency_cycle` |

A quest that can't unlock in any order stays locked for good, and so do the quests that need it. A missing dependency in `any` or `count` locks the quest only when the remaining ids can't meet it. An error node without a position, because decoding stopped before `position`, is listed under its chapter.

A chapter whose `visible` and `locked` quests take more than 348,501 characters as JSON is sent to players empty, and operators see the error `chapter_too_large` on the chapter. Operators see the first 500 errors and warnings in the book, each path and value cut to 256 characters. The server log lists all of them in full.

`format/fixtures/invalid/<kind>/` has one broken file per case. Next to each, `<name>.expected.json` gives the JSON path and the reason the loader reports. The schema rejects `missing_field` and `wrong_type`. The loader alone catches `unknown_type`, `duplicate_id`, `unknown_dependency`, checked against the canonical pack, and `newer_format`.

The mod reports the same path and reason, except that it reports `wrong_type` as `invalid_value`, its reason for any value its codecs reject. It also reports `experimental_type` and `experimental_field` for an experimental type or field in a book without `"experimental": true`. Each reason has the translation key `customquesting.error.<reason>`.

## Data model

The schemas list every field with its type and default: [book.json](../format/schema/book.json), [chapter.json](../format/schema/chapter.json), [quest.json](../format/schema/quest.json), and the definitions they share in [defs.json](../format/schema/defs.json). `defs.json` picks the fragment for each task and reward by its `type`, and accepts a type without a fragment as any object.

Stable allows one book per pack. A chapter's `book` field is optional, so a mod can ship a chapter without knowing the pack's book. A chapter without it belongs to the first book by id. A pack without a book file gets the book `customquesting:default`, with every field at its default.

A quest's chapter is its id minus the last path segment: `examplepack:getting_started/iron_pickaxe` is in chapter `examplepack:getting_started`.

Fields for experimental features, such as `repeat` and `exclusive`, are in [FEATURES.md](FEATURES.md) and marked with `"x-cq-experimental": true` in the schema.

Dependencies are a list of quest ids, all required. `{ "any": [...] }` and `{ "count": 2, "of": [...] }` express the other cases. `count` is at most the number of ids in `of`. An id listed twice in the same list makes the quest invalid, also when one copy leaves out `minecraft:`.

Every task and reward has an `id`, unique within its quest. Editors generate it when the task or reward is added. Progress and claims are keyed by it, so reordering or inserting tasks never moves progress to the wrong one.

## Generic tasks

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

Every counting task accepts `count` and `"distinct": true`, as in "eat 20 different foods", and `"automation": true`, which counts [fake players](DESIGN.md#progress-and-teams). `criterion` conditions use the trigger's own Mojang codec; the web editor treats them like `predicate`.

### Task fields

Each type's fragment in `format/schema/task/` lists its fields. Every task also has `id` and `type`. Counting tasks also take `count` (default 1), `distinct` and `automation` (both default `false`). An entity or block filter has the fields of an [item filter](#item-filters): `id`, `tag` and a raw `predicate`, in `EntityPredicate` or `BlockPredicate`.

| Type | Fields | Fragment |
|---|---|---|
| `item` | `item`, an item filter, required. `count`, default 1. `consume`, default `false`: the task completes when the stores hold the items; with `true` the player hands them in with **Submit**. `from`, default `["inventory"]` | [item.json](../format/schema/task/item.json) |
| `fluid` | `fluid`, a fluid `id` or `tag`, required. `amount` in millibuckets, default 1000; the mod converts to droplets on Fabric. `from` | [fluid.json](../format/schema/task/fluid.json) |
| `energy` | `amount`, required: FE on NeoForge, Team Reborn Energy's E on Fabric, counted 1:1. `from` | [energy.json](../format/schema/task/energy.json) |
| `xp` | `levels`, required. `consume`, default `false` | [xp.json](../format/schema/task/xp.json) |
| `craft` | `item`, an item filter on the result, required | [craft.json](../format/schema/task/craft.json) |
| `kill` | `entity`: the trigger's `entity` | [kill.json](../format/schema/task/kill.json) |
| `tame` | `entity`: the trigger's `entity` | [tame.json](../format/schema/task/tame.json) |
| `breed` | `entity`: the trigger's `child` | [breed.json](../format/schema/task/breed.json) |
| `block` | `block`: a `location_check` on the trigger's `location`. `action`: `place`, `use` or `any`, default `any` | [block.json](../format/schema/task/block.json) |
| `break` | `block` | [break.json](../format/schema/task/break.json) |
| `use` | `item`: the trigger's `item` | [use.json](../format/schema/task/use.json) |
| `interact` | `entity` and `item`, the held item: the trigger's `entity` and `item` | [interact.json](../format/schema/task/interact.json) |
| `fish` | `item`, each caught item: the trigger's `item` | [fish.json](../format/schema/task/fish.json) |
| `enchant` | `item` and `min_levels`, the fewest levels spent: the trigger's `item` and `levels` | [enchant.json](../format/schema/task/enchant.json) |
| `brew` | `potion`, a potion id: the trigger's `potion` | [brew.json](../format/schema/task/brew.json) |
| `trade` | `entity` and `item`, the item bought: the trigger's `villager` and `item` | [trade.json](../format/schema/task/trade.json) |
| `location` | At least one of `dimension`; `biome` and `structure`, each an `id` or `tag`; `area`, `from` and `to` corners as `[x, y, z]`, both included; and `predicate`, a raw `LocationPredicate` | [location.json](../format/schema/task/location.json) |
| `criterion` | `trigger`, required. `conditions`, in the trigger's codec | [criterion.json](../format/schema/task/criterion.json) |
| `advancement` | `advancement`, required | [advancement.json](../format/schema/task/advancement.json) |
| `stat` | `stat_type`, default `minecraft:custom`. `stat` and `value`, required | [stat.json](../format/schema/task/stat.json) |
| `observe` | `block` or `entity`, exactly one | [observe.json](../format/schema/task/observe.json) |
| `checkmark` | None | [checkmark.json](../format/schema/task/checkmark.json) |

A filter field left out matches anything. `from` lists [store](COMPAT.md#resources-and-stores) ids.

"Built on" names the vanilla trigger where one exists. Every trigger in the table exists in 1.21.1. GameTests in `common/src/gametest` fire each one through the code the game runs for the action, from the packet handler where there is one. What they showed:

- `recipe_crafted` fires once per craft with the recipe id and the ingredients, never the amount. Shift-clicking two oak logs makes eight planks in two crafts and fires it twice. Its `recipe_id` condition is required, so a listener matches one recipe, not a result item. `inventory_changed` fires for every item that reaches the inventory, however it got there. Neither can count crafted items, so `craft` isn't a criterion task. NeoForge's `PlayerEvent.ItemCraftedEvent` fires only from the crafting grid's `ResultSlot`, with the stack's count before a shift-click moved it. Its `ItemSmeltedEvent` fires from the furnace result slot, and again with an empty stack after a shift-click. Neither fires for the stonecutter or smithing table. Fabric API for 1.21.1 has no crafting event.
- `craft` counts in a mixin at the head of `ItemStack.onCraftedBy(Level, Player, int)`, which gets the result and the amount the player took. The result slots of the crafting grid, furnace, blast furnace, smoker, smithing table and stonecutter call it, and so do modded result slots built like them. The villager trade slot calls it too, so the mixin skips calls while a `MerchantMenu` is open. It gets an amount of 0 in two cases, which other mixins count. After a shift-click, the stonecutter and smithing table pass it 0, so one mixin counts what their `quickMoveStack` moved. The anvil shares the smithing table's `ItemCombinerMenu` and doesn't count. A furnace-type result taken with a number key passes 0 because `FurnaceResultSlot` doesn't override `Slot.onSwapCraft`, so another mixin counts the stack where `AbstractContainerMenu` calls `onSwapCraft`. The crafter calls `onCraftedBySystem`, which has no player, so its crafts don't count. The cartography table, loom and anvil call neither.
- `default_block_use` fires only when the block reacts to the click without using the held item, as a note block does. `item_used_on_block` fires when the held item is used on the block, whether the block takes it, as a composter takes seeds, or the item acts, as a block item does when it places a block against it. `any_block_use` fires for both, so `block` uses it for right-clicks. Placing a block against a matching block counts as right-clicking that block.
- `player_interacted_with_entity` fires only when the click does something. An empty hand on a cow fires nothing.
- `location` fires every 20 ticks while the player matches, so a `count` on a location task counts seconds.
- `consume_item` fires when food is eaten. Potions, milk, honey bottles and ominous bottles fire it from their own `finishUsingItem`, read in the source but not tested.
- `brewed_potion` fires whenever the player takes a potion out of a brewing stand's bottle slots, whether or not it brewed there. Putting a potion in and taking it out again completes a `brew` task. NeoForge's `PlayerBrewedPotionEvent` fires from the same `onTake`, so no loader event tells them apart either.
- `fishing_rod_hooked` fires when the player reels in during a bite, with the caught items. In the source, `FishingHook.retrieve` also fires it for a hooked entity, with no items, and fires nothing for a reel-in without a bite. The tests don't cover those two cases.
- `bred_animals` fires when the baby spawns, for the player who fed the parents.
- `tame_animal` fires once, when taming succeeds.
- `player_killed_entity`, `placed_block`, `changed_dimension`, `enchanted_item` and `villager_trade` fire once per kill, placement, dimension change, enchantment at an enchanting table and trade.

## Rewards

Each type's fragment in `format/schema/reward/` lists its fields. Every reward also has `id` and `type`. The rewards inside `choice` and `random` are whole rewards, with their own `id`.

| Type | Gives | Fields | Fragment |
|---|---|---|---|
| `item` | Items | `item`, with `id` and `components`, required. `count`, default 1 | [item.json](../format/schema/reward/item.json) |
| `xp` | Experience | `levels` or `points`, exactly one | [xp.json](../format/schema/reward/xp.json) |
| `loot_table` | A loot table's roll, as `/loot give` rolls a chest table with the player as the entity. Items that don't fit drop at the player's feet | `loot_table`, required | [loot_table.json](../format/schema/reward/loot_table.json) |
| `command` | A command run as the server at permission level 2, at the player's position, where `@s` is the player. Output is dropped; a failure is logged at `warn` with the quest id | `command`, required, without the `/` | [command.json](../format/schema/reward/command.json) |
| `choice` | The rewards the player picks | `rewards`, at least 2. `picks`, default 1 | [choice.json](../format/schema/reward/choice.json) |
| `random` | One reward, picked by weight | `rewards`, at least 2, each `{ "weight": 1, "reward": {...} }`; `weight` defaults to 1 | [random.json](../format/schema/reward/random.json) |
| `advancement` | Every remaining criterion of an advancement | `advancement`, required | [advancement.json](../format/schema/reward/advancement.json) |
| `effect` | A mob effect | `effect` and `duration` in ticks, required; -1 lasts until death or milk. `amplifier`, default 0 | [effect.json](../format/schema/reward/effect.json) |

Loot tables and advancements load with data packs, so the game checks their ids when it gives the reward, not when it loads the quest. If the id doesn't exist, the game logs a `warn` with the quest id and gives nothing for that reward, which still counts as claimed.

## Quest text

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

Any text field also accepts `{ "translate": "key", "fallback": "text" }`. Lang files go in the pack folder's `assets/`, which reaches clients because the folder is also a resource pack. The fallback shows when a client has no translation. Without a `fallback`, that client shows the key.

### Markup

The game parses descriptions by these rules. Text that no rule matches shows as written, so markup never stops a quest from loading.

| Rule | Syntax |
|---|---|
| Lines | `\r\n` reads as `\n`. A line of only spaces and tabs is blank |
| Blocks | A blank line ends a block. A line that starts with `- ` begins a bullet item. A line that starts with 1 to 9 digits, `.` and a space begins an item with that number. Any other line continues the open block or starts a paragraph |
| Line breaks | A newline inside a block is a line break. A list item continues on the next line, so a paragraph after a list needs a blank line before it |
| Emphasis | `*` is italic, `**` bold and `***` both. Stars open if a character other than whitespace follows them, and close if one precedes them. A closing run ends the innermost open emphasis of its kind |
| Unmatched stars | Stars still open at the end of a block show as written. So do stars opened inside an emphasis that closes before them, and runs of 4 or more |
| Tags | `<name:payload>`, with attributes `key=value` before the `>`, each after one or more spaces. Names and keys use `a` to `z`, `0` to `9` and `_`. Payloads and values are characters other than whitespace, `<` and `>`. A tag can't span lines or repeat a key |
| Tag values | Ids follow resource location rules, and an id without a namespace is `minecraft:`. `width` is a whole number from 1, at most 9 digits. A tag with an unknown name, an invalid id, or an attribute it doesn't take shows as written. For now, `ponder` and `guide` tags show as written too |
| Escapes | `\*`, `\<` and `\\` show the second character. A `\` before any other character shows as written |

Emphasis nests and spans line breaks, never blocks: `**bold *both* bold**` and `***both** italic*` both work.

On screen, lines wrap at the last space that fits, or inside a word wider than the line. An item chip is 16 pixels square and never breaks. An image is `width` pixels wide, or the text's width if that's narrower, and keeps its aspect ratio. A line is as tall as its tallest piece. Blocks are a blank line apart, except list items that follow each other. A link to a quest the player can't see shows as plain text.
