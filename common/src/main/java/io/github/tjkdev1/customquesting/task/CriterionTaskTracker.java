package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.HotPath;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementRequirements;
import net.minecraft.advancements.AdvancementRewards;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.CriterionTriggerInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.PlayerAdvancements;

// Listens for criterion tasks through advancement triggers and counts their progress per player. Each loader's mixin
// on PlayerAdvancements calls award and registerListeners. Progress is in memory only; milestone 1 replaces it with
// team progress in SavedData. See docs/COMPAT.md#criterion-tasks.
public final class CriterionTaskTracker {
    public static final CriterionTaskTracker INSTANCE = new CriterionTaskTracker();

    // Every task listener's holder wraps this empty advancement. The holder never enters the advancement tree, the save
    // file or a packet.
    private static final Advancement TASK_ADVANCEMENT = new Advancement(
            Optional.empty(),
            Optional.empty(),
            AdvancementRewards.EMPTY,
            Map.of(),
            AdvancementRequirements.EMPTY,
            false);
    private static final String LISTENER_CRITERION = "task";

    private final Map<ResourceLocation, TaskListener<?>> listeners = new HashMap<>();
    private final Map<UUID, Object2IntOpenHashMap<ResourceLocation>> progress = new HashMap<>();

    public void start(PlayerAdvancements advancements, UUID player, CriterionTask task) {
        TaskListener<?> listener = listeners.computeIfAbsent(
                task.id(), id -> TaskListener.of(task, task.criterion(), new AdvancementHolder(id, TASK_ADVANCEMENT)));
        Object2IntOpenHashMap<ResourceLocation> counts =
                progress.computeIfAbsent(player, uuid -> new Object2IntOpenHashMap<>());
        counts.putIfAbsent(task.id(), 0);
        if (counts.getInt(task.id()) < task.count()) {
            listener.add(advancements);
        }
    }

    // Runs after PlayerAdvancements registers vanilla's listeners, which happens on join and on /reload.
    public void registerListeners(PlayerAdvancements advancements, UUID player) {
        Object2IntOpenHashMap<ResourceLocation> counts = progress.get(player);
        if (counts == null) {
            return;
        }
        for (Object2IntMap.Entry<ResourceLocation> entry : counts.object2IntEntrySet()) {
            TaskListener<?> listener = listenerFor(entry.getKey());
            if (entry.getIntValue() < listener.task().count()) {
                listener.add(advancements);
            }
        }
    }

    // Called at the head of PlayerAdvancements.award for every advancement criterion a player is awarded. Returns
    // true if the holder is a task's, in which case vanilla must not handle it.
    @HotPath
    public boolean award(PlayerAdvancements advancements, UUID player, AdvancementHolder holder) {
        TaskListener<?> listener = listeners.get(holder.id());
        if (listener == null) {
            return false;
        }
        Object2IntOpenHashMap<ResourceLocation> counts = progress.get(player);
        if (counts == null) {
            throw new IllegalStateException("Task " + holder.id() + " fired for player " + player
                    + ", who never started a task; start registers every task listener");
        }
        if (counts.addTo(holder.id(), 1) + 1 == listener.task().count()) {
            listener.remove(advancements);
        }
        return true;
    }

    public int progress(UUID player, ResourceLocation task) {
        Object2IntOpenHashMap<ResourceLocation> counts = progress.get(player);
        return counts == null ? 0 : counts.getInt(task);
    }

    private TaskListener<?> listenerFor(ResourceLocation task) {
        TaskListener<?> listener = listeners.get(task);
        if (listener == null) {
            throw new IllegalStateException("No listener for task " + task + "; start creates one for every task");
        }
        return listener;
    }

    private record TaskListener<T extends CriterionTriggerInstance>(
            CriterionTask task, CriterionTrigger<T> trigger, CriterionTrigger.Listener<T> listener) {
        static <T extends CriterionTriggerInstance> TaskListener<T> of(
                CriterionTask task, Criterion<T> criterion, AdvancementHolder holder) {
            return new TaskListener<>(
                    task,
                    criterion.trigger(),
                    new CriterionTrigger.Listener<>(criterion.triggerInstance(), holder, LISTENER_CRITERION));
        }

        void add(PlayerAdvancements advancements) {
            trigger.addPlayerListener(advancements, listener);
        }

        void remove(PlayerAdvancements advancements) {
            trigger.removePlayerListener(advancements, listener);
        }
    }
}
