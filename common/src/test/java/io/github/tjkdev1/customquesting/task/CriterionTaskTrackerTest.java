package io.github.tjkdev1.customquesting.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mojang.serialization.Codec;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementRequirements;
import net.minecraft.advancements.AdvancementRewards;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.CriterionTriggerInstance;
import net.minecraft.advancements.critereon.CriterionValidator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CriterionTaskTrackerTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final CriterionTaskTracker tracker = new CriterionTaskTracker();
    private final RecordingTrigger trigger = new RecordingTrigger();
    private final UUID player = UUID.randomUUID();
    private final PlayerAdvancements advancements = newAdvancements();

    @Test
    void taskCountsEachFireUntilCompleteThenStopsListening() {
        CriterionTask task = task("eat", 2);
        tracker.start(advancements, player, task);

        trigger.fire(advancements, player);
        assertEquals(1, tracker.progress(player, task.id()));
        assertEquals(1, trigger.listenerCount(advancements));

        trigger.fire(advancements, player);
        assertEquals(2, tracker.progress(player, task.id()));
        assertEquals(0, trigger.listenerCount(advancements));

        trigger.fire(advancements, player);
        assertEquals(2, tracker.progress(player, task.id()));
    }

    @Test
    void awardLeavesAdvancementsThatAreNotTasksToVanilla() {
        CriterionTask task = task("eat", 1);
        tracker.start(advancements, player, task);
        Advancement vanilla = new Advancement(
                Optional.empty(),
                Optional.empty(),
                AdvancementRewards.EMPTY,
                Map.of(),
                AdvancementRequirements.EMPTY,
                false);

        AdvancementHolder holder = new AdvancementHolder(ResourceLocation.withDefaultNamespace("story/root"), vanilla);

        assertFalse(tracker.award(advancements, player, holder));
        assertEquals(0, tracker.progress(player, task.id()));
    }

    @Test
    void awardClaimsTaskHolders() {
        tracker.start(advancements, player, task("eat", 3));

        assertEquals(List.of(true), trigger.fire(advancements, player));
    }

    @Test
    void progressIsKeptPerPlayer() {
        CriterionTask task = task("eat", 5);
        UUID other = UUID.randomUUID();
        PlayerAdvancements otherAdvancements = newAdvancements();
        tracker.start(advancements, player, task);
        tracker.start(otherAdvancements, other, task);

        trigger.fire(advancements, player);
        trigger.fire(advancements, player);
        trigger.fire(otherAdvancements, other);

        assertEquals(2, tracker.progress(player, task.id()));
        assertEquals(1, tracker.progress(other, task.id()));
    }

    @Test
    void registerListenersAddsOnlyIncompleteTasks() {
        CriterionTask done = task("done", 1);
        CriterionTask open = task("open", 2);
        tracker.start(advancements, player, done);
        tracker.start(advancements, player, open);
        trigger.fire(advancements, player);

        PlayerAdvancements rejoined = newAdvancements();
        tracker.registerListeners(rejoined, player);
        assertEquals(1, trigger.listenerCount(rejoined));
        trigger.fire(rejoined, player);

        assertEquals(1, tracker.progress(player, done.id()));
        assertEquals(2, tracker.progress(player, open.id()));
    }

    @Test
    void registerListenersAddsNothingForPlayerWithoutTasks() {
        tracker.start(advancements, player, task("eat", 1));
        PlayerAdvancements stranger = newAdvancements();

        tracker.registerListeners(stranger, UUID.randomUUID());

        assertEquals(0, trigger.listenerCount(stranger));
    }

    @Test
    void startingCompletedTaskAgainKeepsItsProgressAndDoesNotListen() {
        CriterionTask task = task("eat", 1);
        tracker.start(advancements, player, task);
        trigger.fire(advancements, player);

        tracker.start(advancements, player, task);

        assertEquals(1, tracker.progress(player, task.id()));
        assertEquals(0, trigger.listenerCount(advancements));
    }

    @Test
    void progressOfUnknownPlayerOrTaskIsZero() {
        CriterionTask task = task("eat", 1);
        tracker.start(advancements, player, task);

        assertEquals(0, tracker.progress(UUID.randomUUID(), task.id()));
        assertEquals(0, tracker.progress(player, id("other")));
    }

    @Test
    void taskFiringForPlayerWhoNeverStartedATaskFailsLoudly() {
        tracker.start(advancements, player, task("eat", 1));
        PlayerAdvancements stranger = newAdvancements();
        UUID strangerId = UUID.randomUUID();
        AdvancementHolder holder = trigger.holders(advancements).get(0);

        assertThrows(IllegalStateException.class, () -> tracker.award(stranger, strangerId, holder));
    }

    private CriterionTask task(String name, int count) {
        return new CriterionTask(id(name), new Criterion<>(trigger, new Conditions()), count);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("customquesting", "task/test/" + name);
    }

    // Without a server, PlayerAdvancements only needs an empty advancement manager and a file that doesn't exist.
    private static PlayerAdvancements newAdvancements() {
        return new PlayerAdvancements(
                null, null, new ServerAdvancementManager(null), Path.of("missing-advancements.json"), null);
    }

    private record Conditions() implements CriterionTriggerInstance {
        @Override
        public void validate(CriterionValidator validator) {}
    }

    // Stores listeners the way SimpleCriterionTrigger does. fire stands in for vanilla running each listener and the
    // loader mixin passing the award on to the tracker.
    private final class RecordingTrigger implements CriterionTrigger<Conditions> {
        private final IdentityHashMap<PlayerAdvancements, Set<Listener<Conditions>>> listeners =
                new IdentityHashMap<>();

        @Override
        public void addPlayerListener(PlayerAdvancements playerAdvancements, Listener<Conditions> listener) {
            listeners
                    .computeIfAbsent(playerAdvancements, key -> new HashSet<>())
                    .add(listener);
        }

        @Override
        public void removePlayerListener(PlayerAdvancements playerAdvancements, Listener<Conditions> listener) {
            listeners.getOrDefault(playerAdvancements, new HashSet<>()).remove(listener);
        }

        @Override
        public void removePlayerListeners(PlayerAdvancements playerAdvancements) {
            listeners.remove(playerAdvancements);
        }

        @Override
        public Codec<Conditions> codec() {
            return Codec.unit(new Conditions());
        }

        List<Boolean> fire(PlayerAdvancements playerAdvancements, UUID owner) {
            List<Boolean> claimed = new ArrayList<>();
            for (AdvancementHolder holder : holders(playerAdvancements)) {
                claimed.add(tracker.award(playerAdvancements, owner, holder));
            }
            return claimed;
        }

        List<AdvancementHolder> holders(PlayerAdvancements playerAdvancements) {
            List<AdvancementHolder> holders = new ArrayList<>();
            for (Listener<Conditions> listener : listeners.getOrDefault(playerAdvancements, Set.of())) {
                holders.add(listener.advancement());
            }
            return holders;
        }

        int listenerCount(PlayerAdvancements playerAdvancements) {
            return listeners.getOrDefault(playerAdvancements, Set.of()).size();
        }
    }
}
