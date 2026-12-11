package io.github.tjkdev1.customquesting.compat.kubejs;

import dev.latvian.mods.kubejs.event.KubeEvent;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

// Progress belongs to a team, so scripts get the team and its online members as well as the player who acted. Scripts
// read the getters as event.server, event.team, event.player, event.quest and event.players.
public class QuestKubeEvent implements KubeEvent {
    private final MinecraftServer server;
    private final UUID team;
    private final @Nullable UUID player;
    private final ResourceLocation quest;

    QuestKubeEvent(MinecraftServer server, UUID team, @Nullable UUID player, ResourceLocation quest) {
        this.server = server;
        this.team = team;
        this.player = player;
        this.quest = quest;
    }

    public MinecraftServer getServer() {
        return server;
    }

    public UUID getTeam() {
        return team;
    }

    // Null when no single player acted, as for an admin command, and if a script runs after the player left.
    public @Nullable ServerPlayer getPlayer() {
        return player == null ? null : server.getPlayerList().getPlayer(player);
    }

    public ResourceLocation getQuest() {
        return quest;
    }

    public List<ServerPlayer> getPlayers() {
        List<ServerPlayer> players = new ArrayList<>();
        for (UUID member : TeamChanges.of(server).members(team)) {
            ServerPlayer online = server.getPlayerList().getPlayer(member);
            if (online != null) {
                players.add(online);
            }
        }
        return players;
    }
}
