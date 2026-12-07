package io.github.tjkdev1.customquesting.progress;

import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import net.minecraft.resources.ResourceLocation;

public final class TeamProgress {
    private final ProgressStore store;
    final ObjectOpenHashSet<ResourceLocation> completed = new ObjectOpenHashSet<>();
    // Only quests the team hasn't completed have task progress. Completing a quest drops it, so a team holds task
    // counts for its frontier, not for every quest it has done.
    final Object2ObjectOpenHashMap<ResourceLocation, QuestTasks> tasks = new Object2ObjectOpenHashMap<>();

    TeamProgress(ProgressStore store) {
        this.store = store;
    }

    public boolean isComplete(ResourceLocation quest) {
        return completed.contains(quest);
    }

    public void complete(ResourceLocation quest) {
        if (completed.add(quest)) {
            tasks.remove(quest);
            store.setDirty();
        }
    }

    public long count(ResourceLocation quest, String task) {
        QuestTasks questTasks = tasks.get(quest);
        return questTasks == null ? 0 : questTasks.counts.getLong(task);
    }

    public long add(ResourceLocation quest, String task, long amount) {
        Object2LongOpenHashMap<String> counts = questTasks(quest).counts;
        long count = Math.addExact(counts.getLong(task), amount);
        counts.put(task, count);
        store.setDirty();
        return count;
    }

    // Counts the key if the task hasn't seen it before. Returns whether it was new.
    public boolean addDistinct(ResourceLocation quest, String task, ResourceLocation key) {
        QuestTasks questTasks = questTasks(quest);
        if (!questTasks
                .seenKeys
                .computeIfAbsent(task, unused -> new ObjectOpenHashSet<>())
                .add(key)) {
            return false;
        }
        questTasks.counts.addTo(task, 1);
        store.setDirty();
        return true;
    }

    QuestTasks questTasks(ResourceLocation quest) {
        QuestTasks questTasks = tasks.get(quest);
        if (questTasks == null) {
            questTasks = new QuestTasks();
            tasks.put(quest, questTasks);
        }
        return questTasks;
    }

    // Most quests have one or two tasks, and most tasks aren't distinct, so the maps start small.
    static final class QuestTasks {
        final Object2LongOpenHashMap<String> counts = new Object2LongOpenHashMap<>(2);
        // Only distinct tasks have an entry: the keys they have counted, such as the ids of the foods eaten.
        final Object2ObjectOpenHashMap<String, ObjectOpenHashSet<ResourceLocation>> seenKeys =
                new Object2ObjectOpenHashMap<>(0);
    }
}
