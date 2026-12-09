package io.github.tjkdev1.customquesting.reward;

import net.minecraft.server.level.ServerPlayer;

// What every reward type decodes to.
public interface Reward {
    void give(ServerPlayer player);
}
