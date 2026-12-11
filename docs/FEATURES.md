# Features

Status: draft. Every planned feature, with the track it ships on. [RELEASES.md](RELEASES.md#stable-and-experimental-features) defines the tracks and how a feature moves from experimental to stable.

| Track | Meaning |
|---|---|
| **Stable 1.0** | In the first stable release. Must be finished, tested on both loaders, and supported by both editors |
| **Experimental** | In every release, active only in books that set `"experimental": true`. Promoted to stable when it meets the [promotion rules](RELEASES.md#stable-and-experimental-features) |
| **Addon: name** | An [official addon](DESIGN.md#addons), built only on the public API |

A feature that only one loader can support is marked in its notes. Every other feature works on both.

## Quest structure

| Feature | Track | Notes |
|---|---|---|
| Books, chapters, quests, dependencies | Stable 1.0 | |
| Visibility: visible, locked, hidden, secret | Stable 1.0 | |
| Optional quests | Stable 1.0 | Don't count toward chapter completion |
| Multiple books per pack | Experimental | Each book has its own open button and keybind |
| Chapter unlocks | Stable 1.0 | A [condition](COMPAT.md#conditions) on the chapter |
| Exclusive branches | Experimental | Quests in an `exclusive` group: completing or starting one locks the rest. Configurable per group |
| Sub-quests | Experimental | A quest that opens its own map of steps |
| Repeatable and daily quests | Experimental | Reset after completion, on a cooldown, or at a fixed time of day |
| Timed quests | Experimental | A time limit that starts when the quest becomes available or when the player starts it |
| Random and rotating pools | Experimental | A pool shows N quests per player, team or day |
| Date-based quests | Experimental | A `date` condition: date ranges and minimum playtime |
| Team-size scaling | Experimental | Task amounts multiplied by a formula of team size |

## Tasks

| Feature | Track | Notes |
|---|---|---|
| [Generic tasks](FORMAT.md#generic-tasks) | Stable 1.0 | |
| Choice and dialogue | Experimental | The player picks an answer. Also drives branch choices and NPC conversations |
| Deliver to an entity or block | Experimental | Hand in at a specific entity, any mod's NPC included, or at a quest block |
| Quest block hand-in | Experimental | A block that accepts items, fluids and energy from pipes and hoppers over time |
| Survive | Experimental | Stay alive for a duration, optionally inside an area |
| Wave defense | Addon: Challenges | Spawns mobs and manages arenas |

## Rewards

| Feature | Track | Notes |
|---|---|---|
| [Generic rewards](FORMAT.md#rewards) | Stable 1.0 | |
| Claim rules | Stable 1.0 | Manual claim or automatic, set for the book and overridable per quest |
| Team reward rules | Experimental | Each member claims, one claim for the team, or split |
| Recipe unlocks | Experimental | Vanilla recipe book entries |
| Teleport and waypoint | Experimental | Waypoints go through the [hint consumers](COMPAT.md#target-hints) |
| Loot crates | Experimental | An item that opens a `random` reward, with an opening animation |
| Points and reward shop | Addon: Economy | |
| Titles and badges | Addon: Titles | Changes chat and the tab list, where mods often clash |

## Scripting and stages

| Feature | Track | Notes |
|---|---|---|
| KubeJS quest events | Stable 1.0 | Started, progress, completed, claimed, reset; functions to complete and reset quests. NeoForge only: KubeJS has no Fabric build for 1.21.1. See [SCRIPTING.md](SCRIPTING.md) |
| Stages | Stable 1.0 | KubeJS stages and AStages, as [player values](COMPAT.md#player-values) |
| Conditions: `quest`, `stage`, `all`, `any`, `not` | Stable 1.0 | For quest and chapter visibility and availability. Other condition types are experimental |
| Script-defined task and reward types | Experimental | KubeJS and CraftTweaker |
| CraftTweaker events | Experimental | |

## Gating

| Feature | Track | Notes |
|---|---|---|
| Item and recipe locks | Experimental | An item can't be used, placed or crafted until a condition passes |
| Dimension locks | Experimental | Entering a dimension is blocked until a condition passes |

## Quest screen

| Feature | Track | Notes |
|---|---|---|
| Quest map, detail panel, search | Stable 1.0 | |
| Modern flat default theme | Stable 1.0 | See [Default theme](DESIGN.md#default-theme) |
| Theme files and resource pack styling | Stable 1.0 | |
| Theme fonts | Stable 1.0 | A vanilla font from a resource pack, such as a `ttf` provider; see [Theme fonts](DESIGN.md#theme-fonts) |
| Recipe viewer support | Stable 1.0 | JEI, REI, EMI |
| Search filters | Experimental | Done, available, locked, has unclaimed rewards |
| Pinned HUD tracker | Experimental | |
| Toasts and sounds | Stable 1.0 | Vanilla click sounds on the book's buttons and list rows. A toast and a sound when the team completes a quest and when rewards are ready to claim. See [Sounds and toasts](DESIGN.md#sounds-and-toasts) |
| Per-quest toasts and sounds | Experimental | A quest file sets its own sound and toast, or turns them off |
| Notes and bookmarks | Experimental | Stored per player |
| Map decorations | Experimental | Images, text, shapes and arrows on the map |
| Chapter intro pages | Experimental | Shown the first time a chapter opens |
| Animations | Experimental | Unlocks, line flow, hover. Players can turn them off |
| Lore codex | Experimental | Entries unlocked by quests, outside the quest map |

## Accessibility

| Feature | Track | Notes |
|---|---|---|
| Keyboard-only navigation | Experimental | Target: Stable 1.1 |
| Controller support | Experimental | Through Controlify where installed |
| Quest states shown by shape and icon, not only color | Stable 1.0 | Part of the default theme |
| High-contrast theme | Experimental | |
| Text size setting | Experimental | Independent of GUI scale |

## Editing

| Feature | Track | Notes |
|---|---|---|
| Web editor, hosted site | Stable 1.0 | Save, then reload in game |
| Web editor, served by the game client | Experimental | Required for live sync |
| Desktop editor app | Experimental | The same web build in a desktop wrapper |
| In-game editor, quick edits | Stable 1.0 | Placement, dependencies, task and reward forms, plain Markdown; see [EDITORS.md](EDITORS.md#two-editors) |
| In-game editor, parity with the web editor | Experimental | |
| Markdown text with live preview | Stable 1.0 | |
| WYSIWYG text mode | Experimental | Both editors. Stores the same Markdown and tags |
| Live sync, local | Experimental | Editor and a game on the same computer |
| Live sync, remote server | Experimental | Through the game client; see [EDITORS.md](EDITORS.md#security) |
| Templates and copy between chapters and books | Experimental | |
| Translation workflow | Experimental | Moves inline text to lang files and lists untranslated keys |
| Book linter | Experimental | Unreachable quests, dependency loops, missing items, tasks for uninstalled mods |
| Playtest mode | Experimental | Simulates a player without a world |
| Wiki export | Experimental | Static site or Markdown. Web editor only |
| Coverage report | Experimental | See [COMPAT.md](COMPAT.md#coverage-report) |
| Pack manifest reading | Experimental | packwiz and CurseForge manifests. Web editor only |
| Editor plugins | Experimental | Web editor only. See [Addons](DESIGN.md#addons) and [EDITORS.md](EDITORS.md#security) |
| Player-authored books | Experimental | Behind a permission; off by default |

## Multiplayer and servers

| Feature | Track | Notes |
|---|---|---|
| Team progress | Stable 1.0 | |
| Team mod support | Stable 1.0 | FTB Teams, Argonauts, Open Parties and Claims |
| Admin commands | Stable 1.0 | Complete, reset and inspect any player or team |
| Admin screen | Experimental | The same actions in a UI |
| Book updates on existing worlds | Stable 1.0 | `previous_ids`, removed quests and changed tasks migrate progress; see [DESIGN.md](DESIGN.md#progress-and-teams) |
| Completion announcements | Experimental | |
| Leaderboards | Experimental | Counts completions only |
| Progress backups and rollback | Experimental | |
| Cross-server progress | Addon: Network | MySQL or Redis |
| Web dashboard and public data API | Addon: Web | |
| Discord bot and webhooks | Addon: Discord | |
| Stuck-point analytics | Addon: Analytics | Off until installed; data stays on the server |

## Content and import

| Feature | Track | Notes |
|---|---|---|
| Mods ship chapters in their jar | Stable 1.0 | Falls out of quests being datapack data |
| FTB Quests importer | Stable 1.0 | |
| Heracles and Better Questing importers | Experimental | |
| Quest NPCs | Addon: NPCs | Models, dialogue screens |
