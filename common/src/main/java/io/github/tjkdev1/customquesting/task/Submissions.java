package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

// Hand-ins of submission tasks from the client. Runs on the server thread only.
public final class Submissions {
    private Submissions() {}

    // The client is untrusted: the quest has to be on the team's frontier and visible to the player, and the task one
    // the player hands in. Spectators are ignored, as they are for every task, and so is a dead player, whose levels
    // and items are about to go.
    public static void handIn(
            ServerPlayer player, QuestIndex index, QuestStates states, ResourceLocation id, String task) {
        int quest = index.indexOf(id);
        if (quest < 0 || player.isSpectator() || !player.isAlive()) {
            return;
        }
        UUID team = states.team(player.getUUID());
        if (!states.frontier(team).contains(quest) || !states.isVisible(team, quest)) {
            return;
        }
        for (Entry<?> entry : index.quest(quest).tasks()) {
            if (entry.id().equals(task)) {
                handIn(player, states, team, quest, entry);
                return;
            }
        }
    }

    private static <T> void handIn(ServerPlayer player, QuestStates states, UUID team, int quest, Entry<T> task) {
        switch (task.type()) {
            case TaskType<T> type -> type.shape().handIn(player, states, team, quest, task);
            case RewardType<T> type ->
                throw new IllegalStateException("Reward type " + type.id() + " in the tasks of a quest; Quest.codec"
                        + " decodes tasks with the task types only");
        }
    }
}
