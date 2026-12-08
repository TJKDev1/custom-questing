package io.github.tjkdev1.customquesting.task;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.advancements.critereon.ItemSubPredicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

// Counts craft tasks per player. Each loader's mixins call craft with the result and the amount the player took from
// a result slot. Progress is in memory only; milestone 1 replaces it with team progress in SavedData. See
// docs/FORMAT.md#generic-tasks.
public final class CraftTaskTracker {
    public static final CraftTaskTracker INSTANCE = new CraftTaskTracker();

    private final Map<UUID, List<CraftTask>> incomplete = new HashMap<>();
    private final Map<UUID, Object2IntOpenHashMap<ResourceLocation>> progress = new HashMap<>();

    public void start(UUID player, CraftTask task) {
        Object2IntOpenHashMap<ResourceLocation> counts =
                progress.computeIfAbsent(player, uuid -> new Object2IntOpenHashMap<>());
        List<CraftTask> tasks = incomplete.computeIfAbsent(player, uuid -> new ArrayList<>());
        if (counts.getInt(task.id()) < task.count() && !tasks.contains(task)) {
            tasks.add(task);
        }
    }

    public void craft(UUID player, ItemStack result, int amount) {
        List<CraftTask> tasks = incomplete.get(player);
        if (tasks == null) {
            return;
        }
        Object2IntOpenHashMap<ResourceLocation> counts = progress.get(player);
        if (counts == null) {
            throw new IllegalStateException("Player " + player + " has craft tasks but no progress; start adds both");
        }
        // Backwards, so removing a completed task doesn't skip the next one.
        for (int i = tasks.size() - 1; i >= 0; i--) {
            CraftTask task = tasks.get(i);
            if (matches(task.result(), result)) {
                int count = Math.min(counts.getInt(task.id()) + amount, task.count());
                counts.put(task.id(), count);
                if (count == task.count()) {
                    tasks.remove(i);
                }
            }
        }
    }

    // ItemPredicate.test, except that it skips empty components and sub-predicates. Iterating them allocates an
    // iterator on every call unless escape analysis removes it: DataComponentPredicate.EMPTY holds List.of(), and the
    // builder's sub-predicates are Guava's ImmutableMap. DataComponentPredicate has no public way to build an empty
    // predicate whose iterator is shared.
    private static boolean matches(ItemPredicate predicate, ItemStack stack) {
        if (predicate.items().isPresent() && !stack.is(predicate.items().get())) {
            return false;
        }
        if (!predicate.count().matches(stack.getCount())) {
            return false;
        }
        if (!predicate.components().alwaysMatches() && !predicate.components().test(stack)) {
            return false;
        }
        if (predicate.subPredicates().isEmpty()) {
            return true;
        }
        for (ItemSubPredicate subPredicate : predicate.subPredicates().values()) {
            if (!subPredicate.matches(stack)) {
                return false;
            }
        }
        return true;
    }

    public int progress(UUID player, ResourceLocation task) {
        Object2IntOpenHashMap<ResourceLocation> counts = progress.get(player);
        return counts == null ? 0 : counts.getInt(task);
    }
}
