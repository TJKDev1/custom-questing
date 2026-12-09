package io.github.tjkdev1.customquesting.task;

import com.mojang.datafixers.util.Unit;
import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.TaskType;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

// A manual task: done when a member of the team clicks it.
public final class CheckmarkTask {
    public static final TaskType<Unit> TYPE = new TaskType<>(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "checkmark"),
            MapCodec.unit(Unit.INSTANCE),
            false,
            List.of());

    private CheckmarkTask() {}

    // The client is untrusted: the quest has to be on the team's frontier and visible to the player, and the task a
    // checkmark the team hasn't clicked yet. Spectators are ignored, as they are for every task.
    public static void click(
            ServerPlayer player, QuestIndex index, QuestStates states, ResourceLocation id, String task) {
        int quest = index.indexOf(id);
        if (quest < 0 || player.isSpectator()) {
            return;
        }
        UUID team = states.team(player.getUUID());
        if (!states.frontier(team).contains(quest)
                || !states.isVisible(team, quest)
                || ProgressStore.get(player.server).team(team).count(id, task) > 0) {
            return;
        }
        for (Entry<?> entry : index.quest(quest).tasks()) {
            if (entry.id().equals(task) && entry.type().equals(TYPE)) {
                // TODO(#102): take each task's target from its shape. Checkmark is the only registered task type,
                // and it's done at 1.
                states.add(team, quest, task, 1, done -> 1);
                return;
            }
        }
    }
}
