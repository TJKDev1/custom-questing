package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Entry;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementRequirements;
import net.minecraft.advancements.AdvancementRewards;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.CriterionTriggerInstance;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.level.storage.loot.LootContext;
import org.jspecify.annotations.Nullable;

// The event source of criterion tasks. Starting a task for a player adds a listener to its trigger on the player's
// advancements, so the trigger matches the conditions. PlayerAdvancementsMixin calls award, registerListeners and
// stopListening. Runs on the server thread only. See docs/COMPAT.md#criterion-tasks.
public final class CriterionTaskTracker extends CounterSource<Unit> {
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
    private static final String HOLDER_PREFIX = "task/";

    private final Object2ObjectOpenHashMap<UUID, PlayerTasks> players = new Object2ObjectOpenHashMap<>();
    // The player whose SimpleCriterionTrigger.trigger call is running, or null. Other triggers' events count as the
    // player's own.
    private @Nullable ServerPlayer triggering;
    // triggerFake's matches, kept between calls so an event allocates nothing.
    private final ObjectArrayList<Started<?>> matches = new ObjectArrayList<>();

    // A listener is a record compared by value, so each task needs a holder id of its own.
    static ResourceLocation holderId(ResourceLocation quest, String task) {
        return ResourceLocation.fromNamespaceAndPath(
                CustomQuesting.MOD_ID, HOLDER_PREFIX + quest.getNamespace() + "/" + quest.getPath() + "/" + task);
    }

    @Override
    void start(UUID player, CounterListener<?, Unit> counter) {
        if (!(counter.task.value().fields() instanceof CriterionTask.Conditions conditions)) {
            throw new IllegalStateException("Task " + counter.task.id() + " started on the criterion tracker without"
                    + " a criterion; only the criterion task type uses it");
        }
        ResourceLocation id = holderId(counter.frontier.index().id(counter.quest), counter.task.id());
        PlayerTasks tasks = players.computeIfAbsent(player, uuid -> new PlayerTasks());
        Started<?> started = Started.of(counter, conditions.criterion(), new AdvancementHolder(id, TASK_ADVANCEMENT));
        Started<?> replaced = tasks.started.put(id, started);
        if (tasks.advancements != null) {
            if (replaced != null) {
                replaced.remove(tasks.advancements);
            }
            started.add(tasks.advancements);
        }
    }

    @Override
    void stop(UUID player, QuestStates.Frontier frontier, int quest) {
        PlayerTasks tasks = players.get(player);
        if (tasks == null) {
            return;
        }
        ResourceLocation questId = frontier.index().id(quest);
        List<Entry<?>> entries = frontier.index().quest(quest).tasks();
        for (int i = 0; i < entries.size(); i++) {
            ResourceLocation id = holderId(questId, entries.get(i).id());
            Started<?> started = tasks.started.get(id);
            if (started != null && started.counter.frontier == frontier) {
                tasks.started.remove(id);
                if (tasks.advancements != null) {
                    started.remove(tasks.advancements);
                }
            }
        }
        if (tasks.isEmpty()) {
            players.remove(player);
        }
    }

    // A trigger doesn't say which thing an event was about, so a distinct task counts every event.
    @Override
    @Nullable
    ResourceLocation key(Unit event) {
        return null;
    }

    // Returns the player it replaces, which SimpleCriterionTriggerMixin restores when the call returns: a listener can
    // complete a quest whose rewards fire another trigger before the outer call's other listeners run.
    @HotPath
    public @Nullable ServerPlayer triggering(@Nullable ServerPlayer player) {
        ServerPlayer previous = triggering;
        triggering = player;
        return previous;
    }

    // On NeoForge, a fake player has advancements of its own, which hold no task listener. For a fake player that isn't
    // a spectator, SimpleCriterionTriggerMixin calls this at the head of every trigger call, so the event reaches the
    // tasks of the online player with its UUID, tested as SimpleCriterionTrigger.trigger tests listeners. On Fabric,
    // such a fake player shares the owner's advancements, which the trigger reaches itself. fake is null in a benchmark
    // without a server, where a task whose conditions test the player doesn't count.
    @HotPath
    public void triggerFake(
            CriterionTrigger<?> trigger,
            UUID player,
            PlayerAdvancements advancements,
            @Nullable ServerPlayer fake,
            Predicate<SimpleCriterionTrigger.SimpleInstance> predicate) {
        PlayerTasks tasks = players.get(player);
        if (tasks == null || tasks.advancements == null || tasks.advancements.equals(advancements)) {
            return;
        }
        // A counted event can complete a quest whose rewards fire a nested trigger, which adds its matches after these.
        int start = matches.size();
        try {
            LootContext context = null;
            for (Started<?> started : tasks.started.values()) {
                if (!started.trigger.equals(trigger)
                        || !(started.listener.trigger() instanceof SimpleCriterionTrigger.SimpleInstance instance)
                        || !predicate.test(instance)) {
                    continue;
                }
                Optional<ContextAwarePredicate> condition = instance.player();
                if (condition.isPresent()) {
                    if (fake == null) {
                        continue;
                    }
                    if (context == null) {
                        context = EntityPredicate.createContext(fake, fake);
                    }
                    if (!condition.get().matches(context)) {
                        continue;
                    }
                }
                matches.add(started);
            }
            for (int i = start; i < matches.size(); i++) {
                Started<?> started = matches.get(i);
                if (started.equals(
                        tasks.started.get(started.listener.advancement().id()))) {
                    started.counter.fire(true, Unit.INSTANCE);
                }
            }
        } finally {
            matches.size(start);
        }
    }

    // Runs after PlayerAdvancements registers vanilla's listeners, which happens on join and on /reload.
    public void registerListeners(PlayerAdvancements advancements, UUID player) {
        PlayerTasks tasks = players.computeIfAbsent(player, uuid -> new PlayerTasks());
        tasks.advancements = advancements;
        for (Started<?> started : tasks.started.values()) {
            started.add(advancements);
        }
    }

    // Runs before PlayerAdvancements removes every listener, which happens when the player leaves and on /reload. A
    // fake player's advancements share the player's UUID, so only the advancements that registered count.
    public void stopListening(PlayerAdvancements advancements, UUID player) {
        PlayerTasks tasks = players.get(player);
        if (tasks != null && advancements.equals(tasks.advancements)) {
            tasks.advancements = null;
            if (tasks.isEmpty()) {
                players.remove(player);
            }
        }
    }

    // Called at the head of PlayerAdvancements.award for every advancement criterion a player is awarded. Returns
    // true if the holder is a task's, in which case vanilla must not handle it. A trigger collects its matching
    // listeners before running them, so a task stopped by an earlier listener of the same event can still be awarded.
    // On Fabric, a fake player with its owner's UUID shares the owner's advancements, and counts only for tasks with
    // automation.
    // owner is the player of the advancements, which a benchmark without a server leaves null. A spectator's events
    // never count, as for every task.
    @HotPath
    public boolean award(
            PlayerAdvancements advancements, @Nullable ServerPlayer owner, UUID player, AdvancementHolder holder) {
        ResourceLocation id = holder.id();
        if (!id.getNamespace().equals(CustomQuesting.MOD_ID) || !id.getPath().startsWith(HOLDER_PREFIX)) {
            return false;
        }
        PlayerTasks tasks = players.get(player);
        Started<?> started = tasks == null ? null : tasks.started.get(id);
        ServerPlayer source = triggering != null ? triggering : owner;
        if (started != null && (source == null || !source.isSpectator())) {
            started.counter.fire(source != null && Platform.CURRENT.isFakePlayer(source), Unit.INSTANCE);
        }
        return true;
    }

    // One player's started tasks by holder id, and the advancements that hold their listeners while the player is
    // online.
    private static final class PlayerTasks {
        private final Object2ObjectOpenHashMap<ResourceLocation, Started<?>> started = new Object2ObjectOpenHashMap<>();
        private @Nullable PlayerAdvancements advancements;

        boolean isEmpty() {
            return started.isEmpty() && advancements == null;
        }
    }

    private record Started<T extends CriterionTriggerInstance>(
            CounterListener<?, Unit> counter, CriterionTrigger<T> trigger, CriterionTrigger.Listener<T> listener) {
        static <T extends CriterionTriggerInstance> Started<T> of(
                CounterListener<?, Unit> counter, Criterion<T> criterion, AdvancementHolder holder) {
            return new Started<>(
                    counter,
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
