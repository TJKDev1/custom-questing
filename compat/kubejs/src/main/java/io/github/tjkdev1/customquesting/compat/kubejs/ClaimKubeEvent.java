package io.github.tjkdev1.customquesting.compat.kubejs;

import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

// Claims belong to the player, not the team. The team is the player's team when they claimed.
public final class ClaimKubeEvent extends QuestKubeEvent {
    private final UUID player;
    private final String reward;

    ClaimKubeEvent(MinecraftServer server, UUID team, UUID player, ResourceLocation quest, String reward) {
        super(server, team, quest);
        this.player = player;
        this.reward = reward;
    }

    // Only an online player can claim, so this is null only if a script runs after the player left.
    public @Nullable ServerPlayer getPlayer() {
        return getServer().getPlayerList().getPlayer(player);
    }

    public String getReward() {
        return reward;
    }
}
