package io.github.tjkdev1.customquesting.compat.kubejs;

import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

// The count is the task's new total for the team.
public final class TaskKubeEvent extends QuestKubeEvent {
    private final String task;
    private final long count;

    TaskKubeEvent(MinecraftServer server, UUID team, UUID player, ResourceLocation quest, String task, long count) {
        super(server, team, player, quest);
        this.task = task;
        this.count = count;
    }

    public String getTask() {
        return task;
    }

    public long getCount() {
        return count;
    }
}
