# Editors

Status: draft. How books are edited, inside and outside the game, and how that stays safe. Decisions about the quest format itself are in [FORMAT.md](FORMAT.md).

## Two editors

Both editors write [canonical form](FORMAT.md#canonical-form) and test against the same fixtures.

| | Stable 1.0 | With experimental features |
|---|---|---|
| Web editor | Complete: map, dependencies, every task and reward form, Markdown text with preview | Everything in [FEATURES.md](FEATURES.md#editing) |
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
| Hosted site | At `https://tjkdev1.github.io/custom-questing/`, deployed from CI to GitHub Pages: `main` at that address, `dev` at `https://tjkdev1.github.io/custom-questing/dev/`. Opens a pack folder through the File System Access API in Chromium; other browsers import and export a zip |
| Served by the game client | The client mod serves the editor on localhost and relays live edits to the game |
| Desktop app | The same build in a desktop wrapper with direct file access. Not in Stable 1.0; see [Open decisions](DESIGN.md#open-decisions) |

**Open pack** depends on the browser:

- Chrome, Edge and Opera on desktop open the pack folder with `showDirectoryPicker`. The editor asks for read and write access and keeps the folder's handle until the tab closes.
- Firefox, Safari and mobile browsers don't have the File System Access API ([caniuse](https://caniuse.com/native-filesystem-api)). They import a zip with `pack.mcmeta` or `data/` at its root, as Minecraft reads a zipped pack, or inside the zip's one top-level folder, as Explorer and Finder zip a folder. The editor drops the `__MACOSX/` folder that Finder adds. A zip with no pack in either place fails to open with an error. **Export** downloads the pack as a zip, inside the same top-level folder if it had one.

The editor reads `data/<namespace>/customquesting/` and `editor-data/` and skips the rest of the pack. When the pack opens, it reads the book and chapter files. It reads a chapter's quest files when you open the chapter, so a quest file in a chapter you haven't opened isn't checked. It checks each file it reads against the schema and lists a file that fails with its JSON path and reason, as `format/fixtures/invalid/` gives them: `missing_field` or `wrong_type`. The mod reports `wrong_type` as `invalid_value`; see [Bad data](FORMAT.md#bad-data). Any other schema failure, and a file that isn't JSON, is `invalid_value`, as in the mod. The other files open as usual.

The editor reads files with `JSON.parse` and the `context` argument it passes to the reviver. It keeps a whole number past 2^53 as `JSON.rawJSON`, so every digit survives. See [Canonical form](FORMAT.md#canonical-form). Both arrived in browsers built on Chromium 114, Firefox 135 and Safari 18.4 ([MDN compatibility data](https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/JSON/rawJSON#browser_compatibility)). In an earlier browser, a pack with a decimal or a whole number past 2^53 fails to open.

The editor needs item names, icons and tags for whatever mods the pack has. Minecraft's assets can't be redistributed and every pack differs, so the mod exports them. `/customquesting-editor export`, a client command on both loaders, writes `editor-data/` into the pack folder:

- every registered item icon, rendered into a sprite atlas
- registry ids and translated names
- tags, entity types, biomes, structures, advancements and triggers
- the items that have Ponder scenes, with each item's scene ids
- glyph widths of the game font, so the editor wraps text exactly as the game does

Run it again after changing the mod list. `editor-data/` is generated and belongs in `.gitignore`. Without it, the editor still works with raw ids and placeholder icons. When served by the game client, the editor reads the same data live.

The chapter list shows chapters without a group first, then each of the book's `chapter_groups` in order. Within each, chapters sort by `order`, then by id, path before namespace, as the mod sorts them. The selected chapter's map draws a node of `size` 1 as wide as `Theme.NodeStyle.SIZE` at zoom 1, in the default theme's locked colour, with straight lines from each dependency to its dependent. Drag to pan and use the wheel to zoom around the cursor, from a quarter to four times.

The editor reimplements layout, text wrapping and theme rendering in TypeScript, which can drift from the Java version. Both implementations test against the expected node rectangles and line breaks in `format/fixtures/layout/`.

### Editor data

The export writes these files so far. The Ponder scene ids come later.

| File | Contents | Schema |
|---|---|---|
| `registries.json` | Every registry with its entries, each entry's name in the client's language, and its tags with nested tags expanded. Then every advancement with its title. Triggers are the `minecraft:trigger_type` registry, structures are `minecraft:worldgen/structure` and dimensions are `minecraft:dimension`. | [registries.json](../format/schema/editor-data/registries.json) |
| `item-atlas.json` | Each item's atlas image and the position of its icon there | [item-atlas.json](../format/schema/editor-data/item-atlas.json) |
| `item-atlas-<n>.png` | The icons of every item except air, at 32 by 32 pixels, in registry order. See [Item atlas](#item-atlas) | |
| `glyph-widths.json` | The plain and bold advance of every code point in `minecraft:default`; see [Text wrapping](#text-wrapping) | [glyph-widths.json](../format/schema/editor-data/glyph-widths.json) |

Items, blocks, entity types, effects and enchantments are named by the game. An entry of another registry is named only if the language has a key made of the registry's last path segment, the namespace and the path, such as `biome.minecraft.plains`. Structures, triggers and dimensions have no names.

What the export can read depends on where the client is playing:

| World | Reads | Missing |
|---|---|---|
| Singleplayer, or a LAN world this client hosts | The integrated server's registries, tags and advancements | Loot tables, predicates and item modifiers, which 1.21.1 keeps outside the registries |
| Remote server | The registries and tags the server sends | World generation registries other than `minecraft:worldgen/biome`, so structures too, and `minecraft:dimension`. Advancements the server hasn't sent to the exporting player, so the list depends on their progress. 1.21.1 sends an advancement with a display if the player earned it or one below it, or earned its parent or grandparent with no hidden advancement between. It never sends recipe advancements or others without a display |

After a remote export, the chat message says which lists are incomplete. For full lists, export from a singleplayer world with the same mods.

### Item atlas

The export renders each item's default stack as the inventory draws it, at twice the GUI's 16 pixels, into a grid of 64 by 64 icons. A full image is 2,048 by 2,048 pixels and holds 4,096 icons; the last image is only as tall as its rows. A pack with 30,000 items has 8 images. Pixels the item doesn't cover are transparent.

The client renders for at most 8 ms per tick and writes each image on a background thread, so the game keeps running. A message in chat says when the atlas is written. Until then, `/customquesting-editor export` refuses to start again. An item that throws while rendering gets a magenta and black placeholder, and the log names the item and the exception.

The icons use the resource packs the client has enabled when you run the export.

### Text wrapping

`editor/src/text/wrap.ts` breaks text where `Font.split` does in 1.21.1, using the widths from `/customquesting-editor export`. The game's own font produced the lines in `format/fixtures/layout/wrap.json`, 72 cases, and both the Java and the TypeScript wrapping give the same lines for all of them. The spike that checked this is [#12](https://github.com/TJKDev1/custom-questing/issues/12).

The export has 15,657 ranges of equal widths and is about 950 KB. The fixture file holds only the code points its cases use. The rules the game wraps by, which the port copies:

- A newline always breaks. Past the width, a line breaks at its last space and drops that space. A word with no space breaks at the glyph that overflows.
- Each line takes at least one glyph with width, so a width below 1 puts one glyph on each line.
- No other character is a break opportunity: not a hyphen, soft hyphen, zero-width space, no-break space or ideographic space. CJK and Thai text breaks between any two code points.
- Breaks fall between code points, not grapheme clusters. A combining mark, a Thai vowel sign, an emoji joined with U+200D, a variation selector or half of a flag can start the next line.
- `§` and the character after it take no width, whatever that character is, so `ab§` followed by a newline doesn't break there. `§l` adds the bold offset, 1 for bitmap glyphs and 0.5 for unifont glyphs. A color code or `§r` turns bold off. Bold carries over to the next line.
- Advances are floats, and the TypeScript sums them with `Math.fround` as Java does.

What the exported widths can't match:

| Case | Why |
|---|---|
| The **Force Unicode Font** and **Japanese Glyph Variants** options | They change which providers the default font uses. The export has the widths of the client that ran it. |
| Resource packs that replace the font | The export has the widths of the packs loaded when it ran. |
| Text in another font, such as `minecraft:uniform` or a mod's font | The export covers `minecraft:default` only. |
| Arabic and other right-to-left text | The game breaks lines in logical order, then reorders each line with ICU's `Bidi` and shapes Arabic with `ArabicShaping`. The breaks match, but a shaped line draws different glyphs from the ones it was measured with, so it can be wider or narrower than its width. A preview has to reorder and shape lines the same way. |
| Unpaired surrogates | Both read them as U+FFFD. The fixture file can't hold them because Java's UTF-8 writer rejects them, so only a TypeScript unit test covers them. |

## In-game editor

Built on the [UI toolkit](DESIGN.md#screen). On a server, edits go to the server, which checks permission, validates them, writes them to `config/customquesting/pack/`, and runs the [quest-only reload](DESIGN.md#reloading).

## Concurrent edits

Two people can edit the same book at once: two web editors, or a web editor and someone in game.

- Every edit carries the hash of the file it was based on. The server rejects an edit whose base hash doesn't match the file on disk, and the editor shows both versions to merge.
- Edits to different files never conflict, because each quest is its own file.
- The web editor watches the pack folder and reloads a file that changed on disk while it was open, unless it has unsaved changes to that file.
  It watches with `FileSystemObserver`, in browsers built on Chromium 133 and later ([Chrome Platform Status](https://chromestatus.com/feature/4622243656630272)). A change under `data/` or `editor-data/` rereads the pack, and so does a report of missed changes. Changes elsewhere in the folder, such as `.git/` or `assets/`, don't. Earlier Chromium versions and a zip don't reload. If the browser stops watching, for example because the folder was moved, the editor says so.

## Live sync

`/customquesting editor open` starts the local editor server in the game client and opens the browser. The editor and the client then exchange edits both ways: edits appear in game as they're made, and the editor shows real progress and live registry data.

On a remote server, the client relays edits to the server, which applies them only if the player has edit permission. The server opens no port of its own. A direct connection to a server without a game client belongs in the Web addon.

Without live sync, the mod watches `config/customquesting/pack/` in singleplayer. Once the folder has had no change for 250 ms, it runs the quest-only reload, so a save that writes several files reloads once. On servers, run `/customquesting reload`.

## Permissions

| Permission | Default | Allows |
|---|---|---|
| `customquesting.edit` | Permission level 2 | Editing pack books, and running `/customquesting reload` and `/customquesting import ftbquests` |
| `customquesting.edit.personal` | Nobody | Players creating their own books, stored in the world |
| `customquesting.admin` | Permission level 2 | Admin commands: complete, reset, inspect |

`command` rewards run at permission level 2, so editing pack books never goes to anyone below that level.

A permission level default applies to the level of the command source, as for vanilla commands. A command run through `execute as <player>`, a function or a command block has that source's level, not the player's own.

On NeoForge, confirmed against 21.1.268, the nodes are registered in `PermissionGatherEvent.Nodes`. Their default resolver applies the defaults to the player's own level, for other mods that query them through NeoForge's permission API. While NeoForge's default handler, `neoforge:default_handler`, is active, the mod applies the defaults to the source's level. With another handler, chosen by `permissionHandler` in NeoForge's server config, that handler answers for sources with a player, and other sources get the defaults.

On Fabric, confirmed against fabric-permissions-api 0.3.1, the mod asks the library only if a mod with the id `fabric-permissions-api-v0` is loaded. The library asks the permissions mod, and if no mod answers, the defaults apply to the source's level. Without the library, the defaults apply. Permissions mods ship it in their jar; LuckPerms does. We compile against it and don't ship it:

- Maven Central: `me.lucko:fabric-permissions-api`, MIT license.
- We compile against 0.3.1, whose `Entity` overloads call 1.21.1's `Entity.createCommandSourceStack()`. 0.3.2 and 0.3.3 call the 1.21.2 methods that replaced it, and 0.4.0 and later require 1.21.6. The mod calls only `Permissions.check(SharedSuggestionProvider, String, boolean)`, which is the same in 0.3.1 to 0.3.3.

`runGameTest` on Fabric has the library and a test listener on its `PermissionCheckEvent`. `runGameTestWithoutPermissionsApi` runs the same GameTests with the library disabled through `-Dfabric.debug.disableModIds`.

Personal books can only use rewards on a server allowlist. The default allowlist is empty, so a personal book can track goals but can't create items.

## Security

Live sync and editor plugins are the two places where the mod accepts input from outside the game.

**Local editor server:**

- Listens on 127.0.0.1 only, while the editor session is open, on a port drawn with `SecureRandom` from 49152 to 65535. The operating system's own choice isn't random: Windows hands out ports in order.
- The session token, 32 random bytes, is passed in the URL fragment, which browsers never send to servers or put in logs. The editor page hands it to the WebSocket as the `token` query parameter, because a browser's WebSocket constructor can't set headers. The server compares it with `MessageDigest.isEqual`, whose time doesn't depend on where the first differing byte is. The token dies when the session closes or the game exits.
- Rejects requests whose `Host` isn't `127.0.0.1:<port>` or `localhost:<port>`, with status 421. This blocks DNS rebinding.
- Rejects WebSocket handshakes whose `Origin` is missing or isn't the hosted editor or the local server itself, with status 403, so other web pages can't reach it. Browsers always send `Origin` with a WebSocket handshake. The hosted editor's origin is `https://tjkdev1.github.io`. Every GitHub Pages site of that account shares the origin, so each of them is trusted too. Moving the editor to its own domain means changing the origin in a release. `EditorCommand` passes it to `EditorServer.start`.

**Edits that grant power need a confirmation in game.** A live edit that adds or changes a `command` reward, a `loot_table` reward, or an item reward above the stack size is held until the editing player confirms it in the game client. A compromised hosted site can propose such an edit but can't apply it.

**Server side of live edits:**

- Every edit is checked for permission, base hash, schema validity and size, and rate limited per player.
- Every applied edit is logged with player, file and time in `logs/customquesting-edits.log`.

An in-game edit is a `customquesting:file_edit` payload with a file id, such as `examplepack:customquesting/quest/main/start.json`, a base hash and the file's new content. The server answers each one with a `customquesting:file_edit_result` payload: the outcome, a translated message, and for a stale edit, the file on disk. It checks, in this order:

| Check | Rejected when |
|---|---|
| Permission | The player lacks `customquesting.edit` |
| Rate | The player sent 20 edits in the current window. A window starts at the player's first edit after the last window ended and lasts 10 seconds. Every edit from a player with the permission counts, rejected or not |
| File | The id isn't a book, chapter or quest file, or a path segment is `.`, `..` or a name Windows reserves, such as `con` |
| Codec | The content doesn't decode as that kind of file. A quest decodes with its book's `experimental` flag from the last load |
| Size | The content in canonical form is over 65,536 UTF-8 bytes, or the file on disk is |
| Base hash | It doesn't match the file on disk. The hash is the SHA-256 of the file's bytes in lowercase hex, or empty for a file that doesn't exist yet |

Every check but the size of the file on disk and the base hash runs on the server thread. Those two and the write run on an IO thread, one edit at a time, so no edit's hash check runs while another edit is writing. An accepted edit is written in canonical form to the file in `config/customquesting/pack/data/`, and its log line holds the UTC time, the player's name and UUID, and the file id. The quest-only reload follows on the server thread.

**Editor plugins:**

- Run in a sandboxed iframe with no file system or network access.
- Talk to the editor through a message API that exposes only the data their registered types need.
- A pack's plugins are listed and need the user's approval the first time that pack is opened. The desktop app applies the same rules.
- Plugins run only in the web editor. In game, types from a plugin are edited through their schema forms.

## Local editor server spike

Milestone 0 result, from [issue #10](https://github.com/TJKDev1/custom-questing/issues/10). The code is in `common-exp/src/main/java/io/github/tjkdev1/customquesting/client/livesync/`.

### Server

The server is a `java.net.ServerSocket` with a virtual thread per connection, and our own HTTP request reading, handshake and RFC 6455 framing: five classes, about 530 lines. The alternatives the game already ships:

| Option | Result |
|---|---|
| Netty's HTTP codec | Minecraft 1.21.1 ships `netty-buffer`, `netty-codec`, `netty-common`, `netty-handler`, `netty-resolver` and `netty-transport` 4.1.97, but not `netty-codec-http`, which holds the HTTP and WebSocket handlers. NeoForge 21.1.268 and Fabric Loader 0.20.1 add none. Checked in the 1.21.1 version manifest and NeoForge's Gradle module metadata |
| `com.sun.net.httpserver` | `sun.net.httpserver.ExchangeImpl.sendResponseHeaders` in JDK 21 treats status 101 as a response without a body and closes the exchange, so the connection can't carry WebSocket frames. It's also in the `jdk.httpserver` module, which a trimmed Java runtime can leave out |
| `java.net.ServerSocket` | In `java.base`, so every Java 21 runtime has it. Chosen |

The spike echoes text messages, joined from their fragments. It closes the connection with code 1003 on binary messages, and with 1009 when a frame would take a message past 1 MiB, before reading that frame. Text isn't checked for valid UTF-8 yet, which RFC 6455 asks for with code 1007.

Its threads are virtual threads, which never keep the JVM running, so the game exits with a session open and the operating system frees the port. Nothing starts the server on a dedicated server: only the client entrypoints register the command.

A connection gets 10 seconds in total for its handshake, then it's closed. There's no limit on how many connections can wait for their handshake at once: anything that reaches 127.0.0.1 can open many, each holding a virtual thread for up to 10 seconds.

### Commands

The spike's client command is `/customquesting-editor open` and `close`, registered only in development runs. It prints the address and token in chat, and the client copies chat to `logs/latest.log`. The live sync command opens the browser instead and prints neither.

It has its own root because Fabric API runs a command on the client when its first word is a client command's root, and passes it to the server only on an unknown command or a parse error (`ClientCommandInternals.isIgnoredException` in `fabric-command-api-v2` 2.2.28). Brigadier 1.3.10 throws its unknown argument error for a known root with an unknown subcommand, so with a client `/customquesting` root, Fabric would show that error for `/customquesting reload` instead of sending it. This follows from the sources and a Brigadier test; it wasn't run in game. NeoForge passes unknown arguments to the server (`ClientCommandHandler.runCommand`). So `/customquesting editor open` and `/customquesting editor export` can't be client commands under the server's root on Fabric without forwarding the server's subcommands. The export is `/customquesting-editor export` for that reason, on both loaders. Milestone 1 picks the name of the live sync command.

### Verified

| Check | How |
|---|---|
| Each wrong `Host`, `Origin` and token is rejected, and each accepted form passes | `EditorHandshakeTest` |
| Binds 127.0.0.1 only; nothing answers on the machine's network address | `EditorServerTest` |
| The port comes from 49152 to 65535, and a taken port is skipped | `EditorServerTest` |
| Framing: masking, length fields, control frames, size limit | `EditorSocketTest`, and the JDK's `java.net.http.WebSocket` client against the real server |
| Open, close, and exit with a session open, on both loaders | Development clients for NeoForge 21.1.268 and for Fabric Loader 0.20.1 with Fabric API 0.116.19, with the command typed in game |
| A scripted client from allowed and disallowed origins, in game on both loaders | Node 26's `WebSocket` with the server's own origin, in both host forms: echo. With `https://evil.example`, no `Origin` or a wrong token: refused. Raw requests: 101 when valid, 421 for `Host: rebind.example:<port>` and for a host without the port, 403 for a wrong or missing `Origin` or token |

### Browsers

Unverified: no browser ran against the server. A static test page on another origin in current Chrome, Firefox and Edge is left to [issue #132](https://github.com/TJKDev1/custom-questing/issues/132). From the vendors' documentation:

| Browser | A hosted `https://` page opening `ws://127.0.0.1:<port>` |
|---|---|
| Chrome | Since Chrome 147, WebSocket connections to local addresses trigger the Local Network Access prompt ([release notes](https://developer.chrome.com/release-notes/147)). From a public site to loopback this is the `loopback-network` permission. It's denied without a prompt on an `http://` top-level page. `ws://` to a loopback IP literal or `localhost` is exempt from mixed content blocking. A page served from loopback connecting to loopback isn't checked ([guide](https://developer.chrome.com/docs/modern-web-guidance/guides/security/local-network-access)) |
| Edge | Built on Chromium, so expected to behave as Chrome. No Edge documentation found |
| Firefox | Since Firefox 154, a site opening a WebSocket to a device on the local network asks for permission first ([release notes](https://www.firefox.com/en-US/firefox/154.0/releasenotes/), [bug 2042339](https://bugzilla.mozilla.org/show_bug.cgi?id=2042339)). Loopback counts: the checks cover "local or loopback addresses" and are on by default ([`LocalNetworkAccess` policy](https://firefox-admin-docs.mozilla.org/reference/policies/localnetworkaccess/)). The `loopback-network` permission is on in release builds from Firefox 153, when the `network.lna.blocking` preference became `true` by default ([browser-compat-data #30685](https://github.com/mdn/browser-compat-data/pull/30685), read from Firefox's source). So Firefox 154 and later should prompt for this connection |

So the hosted editor must be served over `https://`, address the server as `127.0.0.1` or `localhost`, and expect a permission prompt in Chrome, Edge and Firefox. Chrome's guide advises opening the connection from a user action instead of on page load. The editor served by the game client is on loopback itself, so it gets no prompt.
