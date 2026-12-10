package io.github.tjkdev1.customquesting.task;

import static io.github.tjkdev1.customquesting.quest.TestBook.id;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.CounterTask;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TestBook;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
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
import net.minecraft.util.Unit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CriterionTaskTrackerTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_MEMBER = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private final CriterionTaskTracker tracker = new CriterionTaskTracker();
    private final RecordingTrigger trigger = new RecordingTrigger();
    private final ProgressStore store = new ProgressStore();
    private final TestBook book;
    private final PlayerAdvancements advancements = newAdvancements();

    // The task type has the criterion type's shape, on this test's tracker and trigger.
    CriterionTaskTrackerTest() {
        TypeRegistry<TaskType<?>> types = new TypeRegistry<>();
        types.register(new TaskType<>(
                id("eat"),
                CounterTask.codec(MapCodec.unit(
                        new CriterionTask.Conditions(new Criterion<>(trigger, new TestInstance()), null))),
                new TaskShape.Counter<CriterionTask.Conditions, Unit>(tracker, (conditions, event) -> true),
                false,
                List.of()));
        book = new TestBook(Quest.codec(types, new TypeRegistry<>(), false));
        book.chapter("start", "");
        store.join(OTHER_MEMBER, TEAM);
    }

    private void quest(String path, int count) {
        quest(path, count, "");
    }

    private void quest(String path, int count, String fields) {
        book.quest(
                "start/" + path,
                ", \"tasks\": [{\"id\": \"eat\", \"type\": \"examplepack:eat\", \"count\": " + count + fields + "}]");
    }

    private QuestStates states() {
        return QuestStates.of(store, book.build());
    }

    private long count(String path) {
        return store.team(TEAM).count(id("start/" + path), "eat");
    }

    @Test
    void taskCountsForTheTeamUntilCompleteThenStopsListening() {
        quest("bread", 2);
        tracker.registerListeners(advancements, TEAM);
        QuestStates states = states();
        states.loggedIn(TEAM, TEAM);

        trigger.fire(advancements, TEAM);
        assertEquals(1, count("bread"));
        assertEquals(1, trigger.listenerCount(advancements));

        trigger.fire(advancements, TEAM);
        assertTrue(states.isComplete(TEAM, 0));
        assertEquals(0, trigger.listenerCount(advancements));
    }

    @Test
    void eachMemberListensAndOneMembersEventAddsOnce() {
        quest("bread", 5);
        PlayerAdvancements other = newAdvancements();
        tracker.registerListeners(advancements, TEAM);
        tracker.registerListeners(other, OTHER_MEMBER);
        QuestStates states = states();
        states.loggedIn(TEAM, TEAM);
        states.loggedIn(TEAM, OTHER_MEMBER);

        assertEquals(1, trigger.listenerCount(advancements));
        assertEquals(1, trigger.listenerCount(other));
        trigger.fire(other, OTHER_MEMBER);

        assertEquals(1, count("bread"));
    }

    @Test
    void completingTheQuestStopsEveryMembersListener() {
        quest("bread", 1);
        PlayerAdvancements other = newAdvancements();
        tracker.registerListeners(advancements, TEAM);
        tracker.registerListeners(other, OTHER_MEMBER);
        QuestStates states = states();
        states.loggedIn(TEAM, TEAM);
        states.loggedIn(TEAM, OTHER_MEMBER);

        trigger.fire(advancements, TEAM);

        assertEquals(0, trigger.listenerCount(advancements));
        assertEquals(0, trigger.listenerCount(other));
    }

    // /reload removes every listener, then registers vanilla's again.
    @Test
    void registerListenersAddsTheStartedTasksAgain() {
        quest("bread", 5);
        tracker.registerListeners(advancements, TEAM);
        states().loggedIn(TEAM, TEAM);

        tracker.stopListening(advancements, TEAM);
        PlayerAdvancements reloaded = newAdvancements();
        tracker.registerListeners(reloaded, TEAM);
        trigger.fire(reloaded, TEAM);

        assertEquals(1, trigger.listenerCount(reloaded));
        assertEquals(1, count("bread"));
    }

    // A task started while no advancements are registered listens once they are.
    @Test
    void taskStartedBeforeRegisterListensAfterIt() {
        quest("bread", 5);
        states().loggedIn(TEAM, TEAM);

        tracker.registerListeners(advancements, TEAM);

        assertEquals(1, trigger.listenerCount(advancements));
    }

    @Test
    void loggingOutRemovesTheListenersAndRejoiningAddsNone() {
        quest("bread", 5);
        tracker.registerListeners(advancements, TEAM);
        states().loggedIn(TEAM, TEAM);

        QuestStates.loggedOut(store, TEAM);
        tracker.stopListening(advancements, TEAM);
        PlayerAdvancements rejoined = newAdvancements();
        tracker.registerListeners(rejoined, TEAM);

        assertEquals(0, trigger.listenerCount(advancements));
        assertEquals(0, trigger.listenerCount(rejoined));
    }

    // A fake player with the player's UUID has advancements of its own.
    @Test
    void stopListeningOnOtherAdvancementsKeepsThePlayersListeners() {
        quest("bread", 5);
        tracker.registerListeners(advancements, TEAM);
        states().loggedIn(TEAM, TEAM);

        tracker.stopListening(newAdvancements(), TEAM);
        trigger.fire(advancements, TEAM);

        assertEquals(1, count("bread"));
    }

    @Test
    void awardLeavesAdvancementsThatAreNotTasksToVanilla() {
        quest("bread", 1);
        tracker.registerListeners(advancements, TEAM);
        states().loggedIn(TEAM, TEAM);
        Advancement vanilla = new Advancement(
                Optional.empty(),
                Optional.empty(),
                AdvancementRewards.EMPTY,
                Map.of(),
                AdvancementRequirements.EMPTY,
                false);

        AdvancementHolder holder = new AdvancementHolder(ResourceLocation.withDefaultNamespace("story/root"), vanilla);

        assertFalse(tracker.award(advancements, null, TEAM, holder));
        assertEquals(0, count("bread"));
    }

    // A trigger collects its matching listeners before running any, so one that completes the quest can be followed
    // by a listener the completion removed.
    @Test
    void awardClaimsATaskStoppedEarlierInTheSameEvent() {
        quest("bread", 1);
        tracker.registerListeners(advancements, TEAM);
        states().loggedIn(TEAM, TEAM);
        List<AdvancementHolder> holders = trigger.holders(advancements);

        trigger.fire(advancements, TEAM);

        assertTrue(tracker.award(advancements, null, TEAM, holders.get(0)));
    }

    // A trigger doesn't say which thing an event was about, so there is no key to count once.
    @Test
    void distinctTaskCountsEveryEvent() {
        quest("bread", 2, ", \"distinct\": true");
        tracker.registerListeners(advancements, TEAM);
        QuestStates states = states();
        states.loggedIn(TEAM, TEAM);

        trigger.fire(advancements, TEAM);
        trigger.fire(advancements, TEAM);

        assertTrue(states.isComplete(TEAM, 0));
    }

    @Test
    void holderIdNamesTheQuestAndTask() {
        assertEquals(
                ResourceLocation.fromNamespaceAndPath("customquesting", "task/examplepack/start/bread/eat"),
                CriterionTaskTracker.holderId(id("start/bread"), "eat"));
    }

    // Without a server, PlayerAdvancements only needs an empty advancement manager and a file that doesn't exist.
    private static PlayerAdvancements newAdvancements() {
        return new PlayerAdvancements(
                null, null, new ServerAdvancementManager(null), Path.of("missing-advancements.json"), null);
    }

    private record TestInstance() implements CriterionTriggerInstance {
        @Override
        public void validate(CriterionValidator validator) {}
    }

    // Stores listeners the way SimpleCriterionTrigger does. fire stands in for vanilla running each listener and the
    // mixin passing the award on to the tracker.
    private final class RecordingTrigger implements CriterionTrigger<TestInstance> {
        private final IdentityHashMap<PlayerAdvancements, Set<Listener<TestInstance>>> listeners =
                new IdentityHashMap<>();

        @Override
        public void addPlayerListener(PlayerAdvancements playerAdvancements, Listener<TestInstance> listener) {
            listeners
                    .computeIfAbsent(playerAdvancements, key -> new HashSet<>())
                    .add(listener);
        }

        @Override
        public void removePlayerListener(PlayerAdvancements playerAdvancements, Listener<TestInstance> listener) {
            listeners.getOrDefault(playerAdvancements, new HashSet<>()).remove(listener);
        }

        @Override
        public void removePlayerListeners(PlayerAdvancements playerAdvancements) {
            listeners.remove(playerAdvancements);
        }

        @Override
        public Codec<TestInstance> codec() {
            return Codec.unit(new TestInstance());
        }

        void fire(PlayerAdvancements playerAdvancements, UUID player) {
            for (AdvancementHolder holder : holders(playerAdvancements)) {
                assertTrue(tracker.award(playerAdvancements, null, player, holder));
            }
        }

        List<AdvancementHolder> holders(PlayerAdvancements playerAdvancements) {
            List<AdvancementHolder> holders = new ArrayList<>();
            for (Listener<TestInstance> listener : listeners.getOrDefault(playerAdvancements, Set.of())) {
                holders.add(listener.advancement());
            }
            return holders;
        }

        int listenerCount(PlayerAdvancements playerAdvancements) {
            return listeners.getOrDefault(playerAdvancements, Set.of()).size();
        }
    }
}
