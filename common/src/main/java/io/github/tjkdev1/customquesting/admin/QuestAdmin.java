package io.github.tjkdev1.customquesting.admin;

import io.github.tjkdev1.customquesting.progress.PlayerClaims;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.progress.RewardKey;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

// Completes and resets quests for /customquesting and for scripts.
public final class QuestAdmin {
    private QuestAdmin() {}

    // Auto rewards go out through RewardClaims, as for a completion by tasks.
    public static void complete(MinecraftServer server, QuestIndex index, UUID team, int quest) {
        QuestStates.of(server, index).complete(team, quest);
    }

    // Clears the claims of the team's current members too; see docs/DESIGN.md#progress-and-teams.
    public static void reset(MinecraftServer server, QuestIndex index, UUID team, int quest) {
        QuestStates.of(server, index).reset(team, quest);
        ProgressStore store = ProgressStore.get(server);
        ResourceLocation id = index.id(quest);
        for (UUID member : TeamChanges.of(server).members(team)) {
            PlayerClaims claims = store.claims(member);
            for (Entry<?> reward : index.quest(quest).rewards()) {
                for (RewardKey key : RewardKey.of(id, reward)) {
                    claims.unclaim(key);
                }
            }
        }
    }
}
