package io.github.tjkdev1.customquesting.resource;

import io.github.tjkdev1.customquesting.HotPath;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;

// The player's experience levels. Taking levels keeps the progress toward the next one.
final class LevelStore implements Store<Unit> {
    @Override
    @HotPath
    public long count(ServerPlayer player, Unit filter) {
        return player.experienceLevel;
    }

    @Override
    public long extract(ServerPlayer player, Unit filter, long amount, boolean simulate) {
        int taken = (int) Math.min(amount, player.experienceLevel);
        if (!simulate) {
            // ServerPlayer's override makes the next tick send the new level to the client.
            player.giveExperienceLevels(-taken);
        }
        return taken;
    }
}
