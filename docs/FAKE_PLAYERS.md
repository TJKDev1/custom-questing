# Fake players from machine mods

An `automation: true` task counts a fake player for the player whose UUID it has; see [DESIGN.md](DESIGN.md#progress-and-teams). On 2026-12-10 we read with `javap` the 1.21.1 NeoForge jars on Modrinth of the machine mods in [COMPAT.md](COMPAT.md#covered-by-generic-tasks):

| Mod | Fake player's UUID | Counts for |
|---|---|---|
| Create 6.0.10 | The deployer saves its placer as `Owner`. `DeployerFakePlayer.getUUID` and its profile return it | The placer |
| Mekanism 10.7.19.85 | The digital miner and lasers call `MekFakePlayer.setEmulatingUUID(getOwnerUUID())`, and `getUUID` returns it | The owner |
| Industrial Foregoing 3.6.40 | `IndustrialBlock.setPlacedBy` stores the placer's UUID in the machine, and `IFFakePlayer` takes it as its profile's id. A machine placed by no one uses `d28b7061-fb92-4064-90fb-7e02b95a72a5` | The placer |
| Ender IO 8.2.14-beta | The farming station builds its profile from `getMachineOwnerOrRandom` | The owner, or no one |
| Immersive Engineering 12.4.2-194 | Turrets, the excavator and the assembler share one profile, `99562b85-bd1a-4ded-bb1a-c307bf0c0133`. Turrets save their owner's name, not a UUID | No one |
| Oritech 1.2.14 | The destroyer, placer and laser arm make a profile with `UUID.randomUUID()` and record no owner | No one |
| Modern Industrialization 2.5.14, Powah 6.2.10 | Their machines use no fake player | |

No compat layer maps fake players to owners. The four mods that record an owner already give the fake player that owner's UUID, and the two that don't record one have no owner to map to. A layer for Immersive Engineering turrets would have to look a player up by name, which breaks when the player renames.
