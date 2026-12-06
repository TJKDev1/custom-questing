# Security

Report a vulnerability through GitHub's private reporting: the **Report a vulnerability** button on the repository's **Security** tab. Don't open a public issue or discussion for it.

Include the mod version, loader, what an attacker can do, and the steps to reproduce it.

## What counts

The parts of the mod that accept input from outside the game, or from players, are described in [docs/EDITORS.md](docs/EDITORS.md#security):

- The local editor server in the game client.
- Live edits relayed to a server, and the in-game confirmation for `command`, `loot_table` and oversized item rewards.
- Editor plugins and their sandbox.
- Network packets from clients, which the server must treat as untrusted.
- Personal books and their reward allowlist.

A pack author with edit permission running commands through `command` rewards is intended behavior, not a vulnerability.

## Supported versions

Security fixes go into the latest release. Older releases don't receive fixes.
