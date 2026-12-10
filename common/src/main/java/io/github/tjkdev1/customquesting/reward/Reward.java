package io.github.tjkdev1.customquesting.reward;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

// What every reward type decodes to, except choice, which needs the player's picks.
public interface Reward {
    // quest names the quest in a warning when the reward can't be given.
    void give(ServerPlayer player, ResourceLocation quest);
}
