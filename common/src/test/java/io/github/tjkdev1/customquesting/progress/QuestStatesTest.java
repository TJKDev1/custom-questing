package io.github.tjkdev1.customquesting.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import org.junit.jupiter.api.Test;

class QuestStatesTest {
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER_PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final Codec<Quest> QUEST;

    static {
        TypeRegistry<TaskType<?>> tasks = new TypeRegistry<>();
        tasks.register(new TaskType<>(id("task"), MapCodec.unit(Unit.INSTANCE), false, List.of()));
        QUEST = Quest.codec(tasks, new TypeRegistry<>(), false);
    }

    private final Map<ResourceLocation, Chapter> chapters = new HashMap<>();
    private final Map<ResourceLocation, Quest> quests = new HashMap<>();
    private final ProgressStore store = new ProgressStore();
    private final QuestEvents events = new QuestEvents();
    private final List<String> published = new ArrayList<>();

    QuestStatesTest() {
        chapter("start");
        events.subscribe(new QuestEvents.Listener() {
            @Override
            public void started(UUID team, ResourceLocation quest) {
                published.add("started " + quest.getPath());
            }

            @Override
            public void taskProgressed(UUID team, ResourceLocation quest, String task, long count) {
                published.add("task " + quest.getPath() + " " + task + " " + count);
            }

            @Override
            public void completed(UUID team, ResourceLocation quest) {
                published.add("completed " + quest.getPath());
            }

            @Override
            public void claimed(UUID player, RewardKey reward) {
                published.add("claimed " + reward.quest().getPath() + " " + reward.reward());
            }

            @Override
            public void reset(UUID team, ResourceLocation quest) {
                published.add("reset " + quest.getPath());
            }
        });
    }

    // Every test task is done at a count of 2.
    private static long target(Entry<?> task) {
        return 2;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("examplepack", path);
    }

    private static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private void chapter(String path) {
        chapters.put(id(path), decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"" + path + "\"}"));
    }

    // fields are written into the quest object after its title.
    private void quest(String path, String fields) {
        quests.put(id(path), decode(QUEST, "{\"title\": \"" + path + "\"" + fields + "}"));
    }

    private QuestIndex index() {
        return new QuestIndex(Map.of(id("main"), decode(Book.CODEC, "{\"format\": 1}")), chapters, quests, List.of());
    }

    private static int quest(QuestIndex index, String path) {
        return index.indexOf(id(path));
    }

    private static Set<String> paths(QuestIndex index, IntSet frontier) {
        return frontier.intStream().mapToObj(quest -> index.id(quest).getPath()).collect(Collectors.toSet());
    }

    @Test
    void allDependenciesNeedEveryQuestComplete() {
        quest("start/a", "");
        quest("start/b", "");
        quest("start/next", ", \"dependencies\": [\"examplepack:start/a\", \"examplepack:start/b\"]");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        int next = quest(index, "start/next");

        assertTrue(states.isLocked(TEAM, next));
        states.complete(TEAM, quest(index, "start/a"));
        assertTrue(states.isLocked(TEAM, next));
        states.complete(TEAM, quest(index, "start/b"));
        assertTrue(states.isAvailable(TEAM, next));
        assertFalse(states.isLocked(TEAM, next));
        states.complete(TEAM, next);
        assertTrue(states.isComplete(TEAM, next));
        assertFalse(states.isAvailable(TEAM, next));
        assertFalse(states.isLocked(TEAM, next));
    }

    @Test
    void anyDependencyNeedsOneQuestComplete() {
        quest("start/a", "");
        quest("start/b", "");
        quest("start/next", ", \"dependencies\": {\"any\": [\"examplepack:start/a\", \"examplepack:start/b\"]}");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        int next = quest(index, "start/next");

        assertTrue(states.isLocked(TEAM, next));
        states.complete(TEAM, quest(index, "start/b"));
        assertTrue(states.isAvailable(TEAM, next));
    }

    @Test
    void countDependencyNeedsThatManyQuestsComplete() {
        quest("start/a", "");
        quest("start/b", "");
        quest("start/c", "");
        quest(
                "start/next",
                ", \"dependencies\": {\"count\": 2, \"of\": [\"examplepack:start/a\", \"examplepack:start/b\","
                        + " \"examplepack:start/c\"]}");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        int next = quest(index, "start/next");

        states.complete(TEAM, quest(index, "start/c"));
        assertTrue(states.isLocked(TEAM, next));
        states.complete(TEAM, quest(index, "start/a"));
        assertTrue(states.isAvailable(TEAM, next));
    }

    @Test
    void completedQuestMissingFromTheBookDoesNotCount() {
        quest("start/a", "");
        quest("start/next", ", \"dependencies\": {\"any\": [\"examplepack:start/a\", \"examplepack:start/removed\"]}");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        store.team(TEAM).complete(id("start/removed"));

        assertTrue(states.isLocked(TEAM, quest(index, "start/next")));
    }

    @Test
    void questLockedForGoodNeverBecomesAvailable() {
        quest("start/a", "");
        quest("start/loop", ", \"dependencies\": {\"any\": [\"examplepack:start/loop\"]}");
        quest(
                "start/after_loop",
                ", \"dependencies\": {\"any\": [\"examplepack:start/a\", \"examplepack:start/loop\"]}");
        quest("start/needs_loop", ", \"dependencies\": [\"examplepack:start/a\", \"examplepack:start/loop\"]");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        int loop = quest(index, "start/loop");

        assertTrue(index.isLocked(loop));
        assertTrue(states.isLocked(TEAM, loop));
        states.complete(TEAM, quest(index, "start/a"));
        assertTrue(states.isAvailable(TEAM, quest(index, "start/after_loop")));
        assertTrue(states.isLocked(TEAM, quest(index, "start/needs_loop")));
        assertEquals(Set.of("start/after_loop"), paths(index, states.frontier(TEAM)));
    }

    @Test
    void visibilityDependsOnState() {
        quest("start/a", "");
        quest("start/visible", ", \"dependencies\": [\"examplepack:start/a\"]");
        quest("start/locked", ", \"dependencies\": [\"examplepack:start/a\"], \"visibility\": \"locked\"");
        quest("start/hidden", ", \"dependencies\": [\"examplepack:start/a\"], \"visibility\": \"hidden\"");
        quest("start/secret", ", \"dependencies\": [\"examplepack:start/a\"], \"visibility\": \"secret\"");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        int hidden = quest(index, "start/hidden");
        int secret = quest(index, "start/secret");

        assertTrue(states.isVisible(TEAM, quest(index, "start/visible")));
        assertTrue(states.isVisible(TEAM, quest(index, "start/locked")));
        assertFalse(states.isVisible(TEAM, hidden));
        assertFalse(states.isVisible(TEAM, secret));

        states.complete(TEAM, quest(index, "start/a"));
        assertTrue(states.isVisible(TEAM, hidden));
        assertFalse(states.isVisible(TEAM, secret));

        states.complete(TEAM, hidden);
        states.complete(TEAM, secret);
        assertTrue(states.isVisible(TEAM, hidden));
        assertTrue(states.isVisible(TEAM, secret));
    }

    @Test
    void completingAndResettingUpdateTheFrontier() {
        quest("start/a", "");
        quest("start/b", ", \"dependencies\": [\"examplepack:start/a\"]");
        quest("start/c", ", \"dependencies\": [\"examplepack:start/b\"]");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        int a = quest(index, "start/a");
        int b = quest(index, "start/b");

        assertEquals(Set.of("start/a"), paths(index, states.frontier(TEAM)));
        states.complete(TEAM, a);
        assertEquals(Set.of("start/b"), paths(index, states.frontier(TEAM)));
        states.complete(TEAM, b);
        assertEquals(Set.of("start/c"), paths(index, states.frontier(TEAM)));

        states.reset(TEAM, b);
        assertEquals(Set.of("start/b"), paths(index, states.frontier(TEAM)));
        states.reset(TEAM, b);
        states.reset(TEAM, a);
        assertEquals(Set.of("start/a"), paths(index, states.frontier(TEAM)));
        assertEquals(List.of("completed start/a", "completed start/b", "reset start/b", "reset start/a"), published);
    }

    @Test
    void completingAQuestTwiceChangesNothing() {
        quest("start/a", "");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);

        states.complete(TEAM, quest(index, "start/a"));
        states.complete(TEAM, quest(index, "start/a"));

        assertEquals(List.of("completed start/a"), published);
    }

    @Test
    void resetDropsTaskProgress() {
        quest("start/a", ", \"tasks\": [{\"id\": \"one\", \"type\": \"examplepack:task\"}]");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        int a = quest(index, "start/a");

        states.add(TEAM, a, "one", 1, QuestStatesTest::target);
        states.reset(TEAM, a);

        assertEquals(0, store.team(TEAM).count(id("start/a"), "one"));
        assertEquals(Set.of("start/a"), paths(index, states.frontier(TEAM)));
        assertEquals(List.of("started start/a", "task start/a one 1", "reset start/a"), published);
    }

    @Test
    void questCompletesWhenAllTasksAreDone() {
        quest(
                "start/a",
                ", \"tasks\": [{\"id\": \"one\", \"type\": \"examplepack:task\"},"
                        + " {\"id\": \"two\", \"type\": \"examplepack:task\"}]");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        int a = quest(index, "start/a");

        states.add(TEAM, a, "one", 2, QuestStatesTest::target);
        assertFalse(states.isComplete(TEAM, a));
        states.add(TEAM, a, "two", 1, QuestStatesTest::target);
        assertFalse(states.isComplete(TEAM, a));
        states.add(TEAM, a, "two", 1, QuestStatesTest::target);

        assertTrue(states.isComplete(TEAM, a));
        assertEquals(
                List.of(
                        "started start/a",
                        "task start/a one 2",
                        "task start/a two 1",
                        "task start/a two 2",
                        "completed start/a"),
                published);
        assertThrows(IllegalStateException.class, () -> states.add(TEAM, a, "one", 1, QuestStatesTest::target));
    }

    @Test
    void questWithAnyTasksRequiredCompletesWhenOneIsDone() {
        quest(
                "start/a",
                ", \"tasks_required\": \"any\", \"tasks\": [{\"id\": \"one\", \"type\": \"examplepack:task\"},"
                        + " {\"id\": \"two\", \"type\": \"examplepack:task\"}]");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        int a = quest(index, "start/a");

        states.add(TEAM, a, "one", 1, QuestStatesTest::target);
        states.add(TEAM, a, "two", 1, QuestStatesTest::target);
        assertFalse(states.isComplete(TEAM, a));
        states.add(TEAM, a, "two", 1, QuestStatesTest::target);

        assertTrue(states.isComplete(TEAM, a));
    }

    @Test
    void claimsArePublished() {
        events.claimed(PLAYER, new RewardKey(id("start/a"), "torches"));

        assertEquals(List.of("claimed start/a torches"), published);
    }

    @Test
    void frontierIsDroppedWhenTheLastMemberLogsOut() {
        quest("start/a", "");
        QuestIndex index = index();
        QuestStates states = new QuestStates(index, store, events);
        store.join(PLAYER, TEAM);
        store.join(OTHER_PLAYER, TEAM);
        states.loggedIn(TEAM);

        QuestStates.loggedOut(store, PLAYER, List.of(PLAYER, OTHER_PLAYER));
        assertNotNull(store.team(TEAM).frontier);
        QuestStates.loggedOut(store, OTHER_PLAYER, List.of(OTHER_PLAYER));
        assertNull(store.team(TEAM).frontier);
    }

    @Test
    void frontierFromAnOlderIndexIsRebuilt() {
        quest("start/a", "");
        QuestIndex before = index();
        new QuestStates(before, store, events).loggedIn(TEAM);
        quest("start/b", "");
        QuestIndex after = index();
        QuestStates states = new QuestStates(after, store, events);

        states.complete(TEAM, quest(after, "start/a"));

        assertEquals(Set.of("start/b"), paths(after, states.frontier(TEAM)));
    }

    @Test
    void mergingProgressDropsTheFrontier() {
        quest("start/a", "");
        QuestStates states = new QuestStates(index(), store, events);
        UUID otherTeam = UUID.fromString("00000000-0000-0000-0000-000000000004");
        states.loggedIn(TEAM);

        store.team(otherTeam);
        store.merge(otherTeam, TEAM);

        assertNull(store.team(TEAM).frontier);
    }

    // A grid of 200 chapters of 50 quests. Each quest depends on the one before it in its chapter, and on the quest in
    // the same place in the chapter before.
    @Test
    void completingAQuestInTenThousandVisitsOnlyItsDependents() {
        int chapterCount = 200;
        int perChapter = 50;
        for (int c = 0; c < chapterCount; c++) {
            chapter("c" + c);
            for (int q = 0; q < perChapter; q++) {
                List<String> dependencies = new ArrayList<>();
                if (q > 0) {
                    dependencies.add("\"examplepack:c" + c + "/q" + (q - 1) + "\"");
                }
                if (c > 0) {
                    dependencies.add("\"examplepack:c" + (c - 1) + "/q" + q + "\"");
                }
                quest("c" + c + "/q" + q, ", \"dependencies\": " + dependencies);
            }
        }
        QuestIndex index = index();
        assertEquals(chapterCount * perChapter, index.size());
        for (int c = 0; c <= 100; c++) {
            for (int q = 0; q <= 10; q++) {
                if (c < 100 || q < 10) {
                    store.team(TEAM).complete(id("c" + c + "/q" + q));
                }
            }
        }
        QuestStates states = new QuestStates(index, store, events);
        states.loggedIn(TEAM);
        long built = states.visits();

        states.complete(TEAM, quest(index, "c100/q10"));

        // The 2 dependents, then their dependencies up to the first incomplete one: c100/q10 and c99/q11 for
        // c100/q11, and c101/q9 for c101/q10.
        assertEquals(5, states.visits() - built);
        assertFalse(states.frontier(TEAM).contains(quest(index, "c100/q10")));
    }
}
