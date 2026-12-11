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
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.SubmissionTask;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TestBook;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.resource.ResourceType;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import org.junit.jupiter.api.Test;

class TaskShapeTest {
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER_PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID OTHER_TEAM = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final ResourceLocation STONE = ResourceLocation.withDefaultNamespace("stone");
    private static final ResourceLocation DIRT = ResourceLocation.withDefaultNamespace("dirt");
    private static final ResourceLocation MODDED_STONE = ResourceLocation.fromNamespaceAndPath("examplemod", "stone");

    // The test events are block ids. A collect task matches the blocks of one namespace.
    private final EventSource<ResourceLocation> source = new EventSource<>(block -> block);
    private final TestBook book;
    private final ProgressStore store = new ProgressStore();

    TaskShapeTest() {
        TypeRegistry<TaskType<?>> types = new TypeRegistry<>();
        types.register(new TaskType<>(
                id("collect"),
                CounterTask.codec(Fields.required("namespace", Codec.STRING)),
                new TaskShape.Counter<>(
                        source, (namespace, block) -> block.getNamespace().equals(namespace)),
                false,
                List.of()));
        types.register(new TaskType<>(
                id("level"),
                Fields.required("value", Codec.LONG),
                new TaskShape.Threshold<Long>(level -> level),
                false,
                List.of()));
        types.register(new TaskType<>(
                id("hand_in"),
                SubmissionTask.codec(
                        MapCodec.unit(Unit.INSTANCE),
                        Fields.required("amount", Fields.POSITIVE_INT),
                        MapCodec.unit(List.of())),
                new TaskShape.Submission<>(new ResourceType<>(MapCodec.unit(Unit.INSTANCE), Map.of())),
                false,
                List.of()));
        types.register(new TaskType<>(
                id("check"), MapCodec.unit(Unit.INSTANCE), new TaskShape.Manual<Unit>(), false, List.of()));
        book = new TestBook(Quest.codec(types, new TypeRegistry<>(), false));
        book.chapter("start", "");
        store.join(PLAYER, TEAM);
        store.join(OTHER_PLAYER, TEAM);
    }

    // fields are written into the quest object after its title.
    private void quest(String path, String fields) {
        book.quest("start/" + path, fields);
    }

    private void quest(String path, String task, String fields) {
        quest(path, ", \"tasks\": [" + task + "]" + fields);
    }

    // Each call is a reload: a new index, which the progress migrates to.
    private QuestStates states() {
        return QuestStates.of(store, book.build());
    }

    private static String collect(String namespace, String fields) {
        return "{\"id\": \"mine\", \"type\": \"examplepack:collect\", \"namespace\": \"" + namespace + "\"" + fields
                + "}";
    }

    private Entry<?> onlyTask(String path) {
        QuestIndex index = book.build();
        return index.quest(index.indexOf(id("start/" + path))).tasks().get(0);
    }

    private static <T> void update(QuestStates states, int quest, Entry<T> task, long value) {
        if (((TaskType<T>) task.type()).shape() instanceof TaskShape.Threshold<T> threshold) {
            threshold.update(states, TEAM, PLAYER, quest, task, value);
        } else {
            throw new AssertionError(task.id() + " isn't a threshold task");
        }
    }

    private static <T> long submit(QuestStates states, int quest, Entry<T> task, long offered) {
        if (((TaskType<T>) task.type()).shape() instanceof TaskShape.Submission<?> submission) {
            return submission.submit(states, TEAM, PLAYER, quest, task, offered);
        }
        throw new AssertionError(task.id() + " isn't a submission task");
    }

    private static <T> void check(QuestStates states, int quest, Entry<T> task) {
        if (((TaskType<T>) task.type()).shape() instanceof TaskShape.Manual<T> manual) {
            manual.check(states, TEAM, PLAYER, quest, task);
        } else {
            throw new AssertionError(task.id() + " isn't a manual task");
        }
    }

    private long count(String path, String task) {
        return store.team(TEAM).count(id("start/" + path), task);
    }

    private boolean isComplete(String path) {
        return store.team(TEAM).isComplete(id("start/" + path));
    }

    @Test
    void counterCountsEachMatchingEvent() {
        quest("a", collect("minecraft", ", \"count\": 3"), "");
        states().loggedIn(TEAM, PLAYER);

        source.fire(PLAYER, false, STONE);
        source.fire(PLAYER, false, MODDED_STONE);
        source.fire(PLAYER, false, STONE);
        assertEquals(2, count("a", "mine"));
        assertFalse(isComplete("a"));
        source.fire(PLAYER, false, DIRT);

        assertTrue(isComplete("a"));
    }

    @Test
    void counterCompletesAtOneByDefault() {
        quest("a", collect("minecraft", ""), "");
        states().loggedIn(TEAM, PLAYER);

        source.fire(PLAYER, false, STONE);

        assertTrue(isComplete("a"));
    }

    @Test
    void distinctCounterCountsEachKeyOnce() {
        quest("a", collect("minecraft", ", \"count\": 3, \"distinct\": true"), "");
        states().loggedIn(TEAM, PLAYER);

        source.fire(PLAYER, false, STONE);
        source.fire(PLAYER, false, STONE);
        source.fire(PLAYER, false, DIRT);

        assertEquals(2, count("a", "mine"));
        assertFalse(isComplete("a"));
        source.fire(PLAYER, false, MODDED_STONE);
        assertFalse(isComplete("a"));
    }

    @Test
    void distinctCounterCompletesAtItsCount() {
        quest("a", collect("minecraft", ", \"count\": 2, \"distinct\": true"), "");
        states().loggedIn(TEAM, PLAYER);

        source.fire(PLAYER, false, STONE);
        source.fire(PLAYER, false, DIRT);

        assertTrue(isComplete("a"));
    }

    // An admin can complete and reset a quest without an event.
    @Test
    void resetQuestCountsOnceAfterAnAdminCompletedIt() {
        quest("a", collect("minecraft", ", \"count\": 5"), "");
        QuestStates states = states();
        states.loggedIn(TEAM, PLAYER);
        int a = states.frontier(TEAM).iterator().nextInt();

        states.complete(TEAM, a);
        states.reset(TEAM, a);
        source.fire(PLAYER, false, STONE);

        assertEquals(1, count("a", "mine"));
    }

    @Test
    void dependentCountsOnceAfterItsDependencyIsResetAndCompletedAgain() {
        quest("a", collect("examplemod", ""), "");
        quest("b", collect("minecraft", ", \"count\": 5"), ", \"dependencies\": [\"examplepack:start/a\"]");
        QuestStates states = states();
        states.loggedIn(TEAM, PLAYER);
        int a = states.frontier(TEAM).iterator().nextInt();

        states.complete(TEAM, a);
        states.reset(TEAM, a);
        source.fire(PLAYER, false, STONE);
        assertEquals(0, count("b", "mine"));
        source.fire(PLAYER, false, MODDED_STONE);
        source.fire(PLAYER, false, STONE);

        assertEquals(1, count("b", "mine"));
    }

    @Test
    void fakePlayersCountOnlyForAutomationTasks() {
        quest("a", collect("minecraft", ", \"count\": 5"), "");
        quest("b", collect("minecraft", ", \"count\": 5, \"automation\": true"), "");
        states().loggedIn(TEAM, PLAYER);

        source.fire(PLAYER, true, STONE);

        assertEquals(0, count("a", "mine"));
        assertEquals(1, count("b", "mine"));
    }

    @Test
    void tasksStartWhenTheirQuestEntersTheFrontier() {
        quest("a", collect("examplemod", ""), "");
        quest("b", collect("minecraft", ", \"count\": 5"), ", \"dependencies\": [\"examplepack:start/a\"]");
        states().loggedIn(TEAM, PLAYER);

        source.fire(PLAYER, false, STONE);
        assertEquals(0, count("b", "mine"));
        source.fire(PLAYER, false, MODDED_STONE);
        source.fire(PLAYER, false, STONE);

        assertTrue(isComplete("a"));
        assertEquals(1, count("b", "mine"));
    }

    @Test
    void tasksStopWhenTheirQuestLeavesTheFrontier() {
        quest("a", collect("examplemod", ", \"count\": 5"), "");
        quest("b", collect("minecraft", ", \"count\": 5"), ", \"dependencies\": [\"examplepack:start/a\"]");
        QuestStates states = states();
        states.loggedIn(TEAM, PLAYER);
        int a = states.frontier(TEAM).iterator().nextInt();

        states.complete(TEAM, a);
        source.fire(PLAYER, false, MODDED_STONE);
        source.fire(PLAYER, false, STONE);
        states.reset(TEAM, a);
        source.fire(PLAYER, false, STONE);

        assertEquals(1, count("b", "mine"));
        assertEquals(0, count("a", "mine"));
    }

    @Test
    void playersWhoLogOutStopTheirTasks() {
        quest("a", collect("minecraft", ", \"count\": 5"), "");
        QuestStates states = states();
        states.loggedIn(TEAM, PLAYER);
        states.loggedIn(TEAM, OTHER_PLAYER);

        QuestStates.loggedOut(store, PLAYER);
        source.fire(PLAYER, false, STONE);
        source.fire(OTHER_PLAYER, false, STONE);
        states.loggedIn(TEAM, PLAYER);
        source.fire(PLAYER, false, STONE);

        assertEquals(2, count("a", "mine"));
    }

    @Test
    void eventThatCompletesAQuestDoesNotCountForItsOtherTasks() {
        quest(
                "a",
                "{\"id\": \"one\", \"type\": \"examplepack:collect\", \"namespace\": \"minecraft\"},"
                        + " {\"id\": \"two\", \"type\": \"examplepack:collect\", \"namespace\": \"minecraft\"}",
                ", \"tasks_required\": \"any\"");
        quest("b", collect("minecraft", ", \"count\": 5"), "");
        states().loggedIn(TEAM, PLAYER);

        source.fire(PLAYER, false, STONE);

        assertTrue(isComplete("a"));
        assertEquals(1, count("b", "mine"));
        source.fire(PLAYER, false, STONE);
        assertEquals(2, count("b", "mine"));
    }

    @Test
    void reloadRestartsTasksOnce() {
        quest("a", collect("minecraft", ", \"count\": 5"), "");
        states().loggedIn(TEAM, PLAYER);

        states();
        source.fire(PLAYER, false, STONE);

        assertEquals(1, count("a", "mine"));
    }

    // The counts follow the newer book's task definitions, so tasks started from the older one must not add to them.
    @Test
    void tasksStopCountingOnceProgressMigratesToANewerBook() {
        quest("a", collect("minecraft", ", \"count\": 5"), "");
        states().loggedIn(TEAM, PLAYER);

        store.migrate(book.build());
        source.fire(PLAYER, false, STONE);

        assertEquals(0, count("a", "mine"));
    }

    @Test
    void renamedQuestKeepsCountingAfterAReload() {
        quest("a", collect("minecraft", ", \"count\": 5"), "");
        states().loggedIn(TEAM, PLAYER);
        source.fire(PLAYER, false, STONE);
        book.removeQuests();
        quest("renamed", collect("minecraft", ", \"count\": 5"), ", \"previous_ids\": [\"examplepack:start/a\"]");

        states();
        source.fire(PLAYER, false, STONE);

        assertEquals(2, count("renamed", "mine"));
    }

    @Test
    void mergedTeamKeepsCounting() {
        quest("a", collect("minecraft", ", \"count\": 5"), "");
        states().loggedIn(TEAM, PLAYER);
        store.team(OTHER_TEAM).complete(id("start/other"));

        store.merge(OTHER_TEAM, TEAM);
        QuestStates.teamChanged(store, PLAYER);
        source.fire(PLAYER, false, STONE);
        source.fire(PLAYER, false, STONE);

        assertEquals(2, count("a", "mine"));
    }

    @Test
    void playerWhoChangesTeamCountsForTheNewTeamOnly() {
        quest("a", collect("minecraft", ", \"count\": 5"), "");
        states().loggedIn(TEAM, PLAYER);

        store.join(PLAYER, OTHER_TEAM);
        QuestStates.teamChanged(store, PLAYER);
        source.fire(PLAYER, false, STONE);
        QuestStates.loggedOut(store, PLAYER);
        source.fire(PLAYER, false, STONE);

        assertEquals(0, count("a", "mine"));
        assertEquals(1, store.team(OTHER_TEAM).count(id("start/a"), "mine"));
    }

    @Test
    void thresholdKeepsTheHighestValue() {
        quest("a", "{\"id\": \"level\", \"type\": \"examplepack:level\", \"value\": 5}", "");
        QuestStates states = states();
        int a = states.frontier(TEAM).iterator().nextInt();

        update(states, a, onlyTask("a"), 3);
        update(states, a, onlyTask("a"), 2);
        assertEquals(3, count("a", "level"));
        update(states, a, onlyTask("a"), 4);
        assertEquals(4, count("a", "level"));
        update(states, a, onlyTask("a"), 7);

        assertTrue(isComplete("a"));
    }

    @Test
    void thresholdCompletesWhenABookUpdateLowersTheTargetToTheCount() {
        quest("a", "{\"id\": \"level\", \"type\": \"examplepack:level\", \"value\": 5}", "");
        QuestStates states = states();
        update(states, states.frontier(TEAM).iterator().nextInt(), onlyTask("a"), 3);
        quest("a", "{\"id\": \"level\", \"type\": \"examplepack:level\", \"value\": 3}", "");

        states = states();
        update(states, states.frontier(TEAM).iterator().nextInt(), onlyTask("a"), 1);

        assertTrue(isComplete("a"));
    }

    @Test
    void submissionCompletesWhenABookUpdateLowersTheAmountToTheCount() {
        quest("a", "{\"id\": \"coins\", \"type\": \"examplepack:hand_in\", \"amount\": 5}", "");
        QuestStates states = states();
        submit(states, states.frontier(TEAM).iterator().nextInt(), onlyTask("a"), 3);
        quest("a", "{\"id\": \"coins\", \"type\": \"examplepack:hand_in\", \"amount\": 3}", "");

        states = states();

        assertEquals(0, submit(states, states.frontier(TEAM).iterator().nextInt(), onlyTask("a"), 4));
        assertTrue(isComplete("a"));
    }

    @Test
    void submissionTakesOnlyWhatTheTaskNeeds() {
        quest("a", "{\"id\": \"coins\", \"type\": \"examplepack:hand_in\", \"amount\": 5}", "");
        QuestStates states = states();
        int a = states.frontier(TEAM).iterator().nextInt();

        assertEquals(3, submit(states, a, onlyTask("a"), 3));
        assertFalse(isComplete("a"));
        assertEquals(2, submit(states, a, onlyTask("a"), 4));

        assertTrue(isComplete("a"));
    }

    @Test
    void manualTaskCompletesWhenChecked() {
        quest("a", "{\"id\": \"read\", \"type\": \"examplepack:check\"}", "");
        QuestStates states = states();
        int a = states.frontier(TEAM).iterator().nextInt();

        check(states, a, onlyTask("a"));

        assertTrue(isComplete("a"));
    }

    @Test
    void manualTaskIsDoneOnlyOnceChecked() {
        quest(
                "a",
                "{\"id\": \"read\", \"type\": \"examplepack:check\"}, {\"id\": \"sign\", \"type\": \"examplepack:check\"}",
                "");
        QuestStates states = states();
        int a = states.frontier(TEAM).iterator().nextInt();

        check(states, a, onlyTask("a"));

        assertFalse(isComplete("a"));
    }
}
