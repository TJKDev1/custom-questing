package io.github.tjkdev1.customquesting.compat.kubejs;

import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

// Claims belong to the player, not the team. The team is the player's team when they claimed.
public final class ClaimKubeEvent extends QuestKubeEvent {
    private final String reward;

    ClaimKubeEvent(MinecraftServer server, UUID team, UUID player, ResourceLocation quest, String reward) {
        super(server, team, player, quest);
        this.reward = reward;
    }

    public String getReward() {
        return reward;
    }
}
