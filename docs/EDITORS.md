# Editors

Status: draft. How books are edited, inside and outside the game, and how that stays safe. Decisions about the quest format itself are in [FORMAT.md](FORMAT.md).

## Two editors

Both editors write [canonical form](FORMAT.md#canonical-form) and test against the same fixtures.

| | Stable 1.0 | With experimental features |
|---|---|---|
| Web editor | Complete: map, dependencies, every task and reward form, Markdown text with preview, linter | Everything in [FEATURES.md](FEATURES.md#editing) |
| In-game editor | Quest placement, dependencies, task and reward forms, plain Markdown text | The same as the web editor, except tools that only make sense outside the game |

Full parity costs every editing feature twice, on top of a text editor we build ourselves. Stable 1.0 limits the in-game editor to quick edits so the stable release ships; parity is the goal for the experimental features. Tools that exist only in the web editor, such as wiki export and pack manifest reading, are marked in FEATURES.md.

## Web editor

The web editor uses React 19 with TypeScript. The owner chose it from the comparison on [issue #15](https://github.com/TJKDev1/custom-questing/issues/15#issuecomment-7464785452), over Svelte 5, Solid 2 and Lit 3:

- Its libraries that build forms from JSON Schema are the most used and longest maintained: react-jsonschema-form (about 2.2 million npm downloads a week) and JSON Forms (about 410,000). Svelte has a maintained one, `@sjsf/form`, at about 22,000. Lit's hasn't had a release since 2024. Counts from npm on 2026-12-06.
- Tiptap and Lexical, the rich text editors considered for WYSIWYG mode, have official React bindings.
- Components are plain TSX, so strict `tsc`, Biome and knip check them without extra tools.

One web app, delivered three ways:

| Delivery | How it reaches files and the game |
|---|---|
| Hosted site | Opens a pack folder through the File System Access API in Chromium; other browsers import and export a zip |
| Served by the game client | The client mod serves the editor on localhost and relays live edits to the game |
| Desktop app | The same build in a desktop wrapper with direct file access |

The editor needs item names, icons and tags for whatever mods the pack has. Minecraft's assets can't be redistributed and every pack differs, so the mod exports them. `/customquesting editor export`, a client command, writes `editor-data/` into the pack folder:

- every registered item icon, rendered into a sprite atlas
- registry ids and translated names
- tags, entity types, biomes, structures, advancements and triggers
- the items that have Ponder scenes, with each item's scene ids
- glyph widths of the game font, so the editor wraps text exactly as the game does

Run it again after changing the mod list. `editor-data/` is generated and belongs in `.gitignore`. Without it, the editor still works with raw ids and placeholder icons. When served by the game client, the editor reads the same data live.

The editor reimplements layout, text wrapping and theme rendering in TypeScript, which can drift from the Java version. Both implementations test against the expected node rectangles and line breaks in `format/fixtures/layout/`.

## In-game editor

Built on the [UI toolkit](DESIGN.md#screen). On a server, edits go to the server, which checks permission, validates them, writes them to `config/customquesting/pack/`, and runs the [quest-only reload](DESIGN.md#reloading).

## Concurrent edits

Two people can edit the same book at once: two web editors, or a web editor and someone in game.

- Every edit carries the hash of the file it was based on. The server rejects an edit whose base hash doesn't match the file on disk, and the editor shows both versions to merge.
- Edits to different files never conflict, because each quest is its own file.
- The web editor watches the pack folder and reloads a file that changed on disk while it was open, unless it has unsaved changes to that file.

## Live sync

`/customquesting editor open` starts the local editor server in the game client and opens the browser. The editor and the client then exchange edits both ways: edits appear in game as they're made, and the editor shows real progress and live registry data.

On a remote server, the client relays edits to the server, which applies them only if the player has edit permission. The server opens no port of its own. A direct connection to a server without a game client belongs in the Web addon.

Without live sync, the mod watches `config/customquesting/pack/` in singleplayer and runs the quest-only reload on change. On servers, run `/customquesting reload`.

## Permissions

| Permission | Default | Allows |
|---|---|---|
| `customquesting.edit` | Permission level 2 | Editing pack books |
| `customquesting.edit.personal` | Nobody | Players creating their own books, stored in the world |
| `customquesting.admin` | Permission level 2 | Admin commands: complete, reset, inspect |

`command` rewards run at permission level 2, so editing pack books never goes to anyone below that level.

A permission level default applies to the level of the command source, as for vanilla commands. A command run through `execute as <player>`, a function or a command block has that source's level, not the player's own.

On NeoForge, confirmed against 21.1.268, the nodes are registered in `PermissionGatherEvent.Nodes`. Their default resolver applies the defaults to the player's own level, for other mods that query them through NeoForge's permission API. While NeoForge's default handler, `neoforge:default_handler`, is active, the mod applies the defaults to the source's level. With another handler, chosen by `permissionHandler` in NeoForge's server config, that handler answers for sources with a player, and other sources get the defaults.

On Fabric, the nodes go through the fabric-permissions-api library when a permissions mod provides it, and fall back to permission levels otherwise. Milestone 0 confirms that part; until then, permission levels decide.

Personal books can only use rewards on a server allowlist. The default allowlist is empty, so a personal book can track goals but can't create items.

## Security

Live sync and editor plugins are the two places where the mod accepts input from outside the game.

**Local editor server:**

- Listens on 127.0.0.1 only, on a random port, while the editor session is open.
- The session token is passed in the URL fragment, which browsers never send to servers or put in logs. Every connection must present it. The token dies when the session closes or the game exits.
- Rejects requests whose `Host` isn't `127.0.0.1:<port>` or `localhost:<port>`. This blocks DNS rebinding.
- Rejects requests whose `Origin` isn't the hosted editor or the local server itself, so other web pages can't reach it.

**Edits that grant power need a confirmation in game.** A live edit that adds or changes a `command` reward, a `loot_table` reward, or an item reward above the stack size is held until the editing player confirms it in the game client. A compromised hosted site can propose such an edit but can't apply it.

**Server side of live edits:**

- Every edit is checked for permission, base hash, schema validity and size, and rate limited per player.
- Every applied edit is logged with player, file and time in `logs/customquesting-edits.log`.

**Editor plugins:**

- Run in a sandboxed iframe with no file system or network access.
- Talk to the editor through a message API that exposes only the data their registered types need.
- A pack's plugins are listed and need the user's approval the first time that pack is opened. The desktop app applies the same rules.
- Plugins run only in the web editor. In game, types from a plugin are edited through their schema forms.

Milestone 0 confirms that a local WebSocket server works from the game client on both loaders, and how browsers' local network access prompts treat a hosted page connecting to it.
