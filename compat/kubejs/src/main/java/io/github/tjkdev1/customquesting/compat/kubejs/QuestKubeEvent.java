package io.github.tjkdev1.customquesting.compat.kubejs;

import dev.latvian.mods.kubejs.event.KubeEvent;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// Progress belongs to a team, so scripts get the team and its online members. Scripts read the getters as
// event.server, event.team, event.quest and event.players.
public class QuestKubeEvent implements KubeEvent {
    private final MinecraftServer server;
    private final UUID team;
    private final ResourceLocation quest;

    QuestKubeEvent(MinecraftServer server, UUID team, ResourceLocation quest) {
        this.server = server;
        this.team = team;
        this.quest = quest;
    }

    public MinecraftServer getServer() {
        return server;
    }

    public UUID getTeam() {
        return team;
    }

    public ResourceLocation getQuest() {
        return quest;
    }

    public List<ServerPlayer> getPlayers() {
        List<ServerPlayer> players = new ArrayList<>();
        for (UUID member : TeamChanges.of(server).members(team)) {
            ServerPlayer player = server.getPlayerList().getPlayer(member);
            if (player != null) {
                players.add(player);
            }
        }
        return players;
    }
}
