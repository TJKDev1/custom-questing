package io.github.tjkdev1.customquesting.compat.kubejs;

import io.github.tjkdev1.customquesting.admin.QuestAdmin;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// Bound as CustomQuesting in server scripts. They do what /customquesting complete and reset do, and a player
// target acts on the player's team, as there.
public final class QuestFunctions {
    private final Supplier<QuestIndex> index;

    public QuestFunctions(Supplier<QuestIndex> index) {
        this.index = index;
    }

    public void complete(ServerPlayer player, ResourceLocation quest) {
        completeTeam(player.server, team(player), quest);
    }

    public void completeTeam(MinecraftServer server, UUID team, ResourceLocation quest) {
        QuestIndex quests = index.get();
        QuestAdmin.complete(server, quests, team, indexOf(quests, quest));
    }

    public void reset(ServerPlayer player, ResourceLocation quest) {
        resetTeam(player.server, team(player), quest);
    }

    public void resetTeam(MinecraftServer server, UUID team, ResourceLocation quest) {
        QuestIndex quests = index.get();
        QuestAdmin.reset(server, quests, team, indexOf(quests, quest));
    }

    private UUID team(ServerPlayer player) {
        return QuestStates.of(player.server, index.get()).team(player.getUUID());
    }

    private static int indexOf(QuestIndex quests, ResourceLocation id) {
        int quest = quests.indexOf(id);
        if (quest < 0) {
            throw new IllegalArgumentException("No quest has the id " + id);
        }
        return quest;
    }
}
