package io.github.tjkdev1.customquesting.progress;

import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2LongOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

public final class TeamProgress {
    private final ProgressStore store;
    final ObjectOpenHashSet<ResourceLocation> completed = new ObjectOpenHashSet<>();
    // Only quests the team hasn't completed have task progress. Completing a quest drops it, so a team holds task
    // counts for its frontier, not for every quest it has done.
    final Object2ObjectOpenHashMap<ResourceLocation, QuestTasks> tasks = new Object2ObjectOpenHashMap<>();
    // Not saved. Null until a member logs in, and again after the last one logs out or the progress merges.
    QuestStates.@Nullable Frontier frontier;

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

    // Returns whether the quest was complete or had task progress.
    boolean reset(ResourceLocation quest) {
        boolean wasComplete = completed.remove(quest);
        boolean changed = tasks.remove(quest) != null || wasComplete;
        if (changed) {
            store.setDirty();
        }
        return changed;
    }

    boolean hasProgress(ResourceLocation quest) {
        return tasks.containsKey(quest);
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

    // Merging into an empty team copies other. A distinct task's count is the number of keys either team has seen.
    void merge(TeamProgress other) {
        frontier = null;
        completed.addAll(other.completed);
        tasks.keySet().removeAll(other.completed);
        for (Map.Entry<ResourceLocation, QuestTasks> quest : other.tasks.entrySet()) {
            if (!completed.contains(quest.getKey())) {
                mergeTasks(quest.getKey(), quest.getValue());
            }
        }
    }

    // Moves the quest's progress to another id the way merge does. Returns whether there was any to move.
    boolean move(ResourceLocation from, ResourceLocation to) {
        QuestTasks moved = tasks.remove(from);
        if (completed.remove(from)) {
            completed.add(to);
            tasks.remove(to);
        } else if (moved == null) {
            return false;
        } else if (!completed.contains(to)) {
            mergeTasks(to, moved);
        }
        frontier = null;
        store.setDirty();
        return true;
    }

    void resetTask(ResourceLocation quest, String task) {
        QuestTasks questTasks = tasks.get(quest);
        if (questTasks == null || !questTasks.counts.containsKey(task)) {
            return;
        }
        questTasks.counts.removeLong(task);
        questTasks.seenKeys.remove(task);
        if (questTasks.counts.isEmpty()) {
            tasks.remove(quest);
        }
        store.setDirty();
    }

    private void mergeTasks(ResourceLocation quest, QuestTasks from) {
        QuestTasks into = questTasks(quest);
        for (Object2LongMap.Entry<String> task : from.counts.object2LongEntrySet()) {
            into.counts.put(task.getKey(), Math.max(into.counts.getLong(task.getKey()), task.getLongValue()));
        }
        for (Map.Entry<String, ObjectOpenHashSet<ResourceLocation>> keys : from.seenKeys.entrySet()) {
            ObjectOpenHashSet<ResourceLocation> seen =
                    into.seenKeys.computeIfAbsent(keys.getKey(), unused -> new ObjectOpenHashSet<>());
            seen.addAll(keys.getValue());
            into.counts.put(keys.getKey(), seen.size());
        }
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
