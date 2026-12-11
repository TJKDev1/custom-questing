package io.github.tjkdev1.customquesting.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.network.ProgressUpdate;
import io.github.tjkdev1.customquesting.network.ProgressUpdate.QuestProgress;
import io.github.tjkdev1.customquesting.network.ProgressUpdate.TaskCount;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.task.TaskShape;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import org.junit.jupiter.api.Test;

class ProgressSyncTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID TEAMMATE = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID OTHER_TEAM = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final Codec<Quest> QUEST;

    static {
        TypeRegistry<TaskType<?>> tasks = new TypeRegistry<>();
        tasks.register(new TaskType<>(
                id("task"), MapCodec.unit(Unit.INSTANCE), new TaskShape.Threshold<>(unit -> 1000), false, List.of()));
        TypeRegistry<RewardType<?>> rewards = new TypeRegistry<>();
        rewards.register(new RewardType<>(id("reward"), MapCodec.unit(Unit.INSTANCE), false, List.of()));
        QUEST = Quest.codec(tasks, rewards, false);
    }

    private final Map<ResourceLocation, Chapter> chapters = new HashMap<>();
    private final Map<ResourceLocation, Quest> quests = new HashMap<>();
    private final ProgressStore store = new ProgressStore();
    private final QuestEvents events = new QuestEvents();
    private final List<Sent> sent = new ArrayList<>();
    private QuestIndex index;
    private final ProgressSync sync =
            new ProgressSync(store, () -> index, (player, update) -> sent.add(new Sent(player, update)));

    ProgressSyncTest() {
        chapter("start");
        chapter("other");
        quest("start/a", ", \"rewards\": [{\"id\": \"r\", \"type\": \"examplepack:reward\"}]");
        quest("start/b", ", \"dependencies\": [\"examplepack:start/a\"]");
        quest("start/c", ", \"dependencies\": [\"examplepack:start/b\"]");
        quest("start/hidden", ", \"visibility\": \"hidden\", \"dependencies\": [\"examplepack:start/c\"]");
        quest("start/secret", ", \"visibility\": \"secret\"");
        quest("other/x", "");
        index = index();
        events.subscribe(sync);
    }

    private record Sent(UUID player, ProgressUpdate update) {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("examplepack", path);
    }

    private static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private void chapter(String path) {
        chapters.put(id(path), decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"" + path + "\"}"));
    }

    // Every quest has one task, logs, done at a count of 1000. fields go after the tasks.
    private void quest(String path, String fields) {
        quests.put(
                id(path),
                decode(
                        QUEST,
                        "{\"title\": \"" + path + "\", \"tasks\": [{\"id\": \"logs\", \"type\": \"examplepack:task\"}]"
                                + fields + "}"));
    }

    private QuestIndex index() {
        return new QuestIndex(Map.of(id("main"), decode(Book.CODEC, "{\"format\": 1}")), chapters, quests, List.of());
    }

    private QuestStates states() {
        return new QuestStates(index, store, events);
    }

    private void add(String quest, long amount) {
        int position = index.indexOf(id(quest));
        states().add(PLAYER, PLAYER, position, index.quest(position).tasks().getFirst(), amount);
    }

    private void complete(String quest) {
        states().complete(PLAYER, index.indexOf(id(quest)));
    }

    private List<ProgressUpdate> flush(int tick) {
        sent.clear();
        sync.flush(tick);
        return sent.stream().map(Sent::update).toList();
    }

    private ProgressUpdate only(int tick) {
        List<ProgressUpdate> updates = flush(tick);
        assertEquals(1, updates.size(), "updates sent");
        return updates.get(0);
    }

    private static Set<String> paths(List<ResourceLocation> ids) {
        return ids.stream().map(ResourceLocation::getPath).collect(Collectors.toSet());
    }

    private static Map<String, QuestProgress> byPath(ProgressUpdate update) {
        return update.quests().stream()
                .collect(Collectors.toMap(quest -> quest.quest().getPath(), quest -> quest));
    }

    private static int bytes(ProgressUpdate update) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        ProgressUpdate.STREAM_CODEC.encode(buffer, update);
        return buffer.readableBytes();
    }

    @Test
    void openingAChapterSendsItsProgressAndTheVisibleFrontier() {
        complete("start/a");
        store.claims(PLAYER).claim(new RewardKey(id("start/a"), "r"));
        add("start/b", 3);
        add("start/secret", 1);
        sync.open(PLAYER, id("start"));

        ProgressUpdate update = only(0);

        assertEquals(id("start"), update.chapter());
        assertTrue(update.frontierReplaced());
        assertEquals(
                Map.of(
                        "start/a", new QuestProgress(id("start/a"), true, List.of(), List.of("r")),
                        "start/b",
                                new QuestProgress(id("start/b"), false, List.of(new TaskCount("logs", 3)), List.of())),
                byPath(update));
        assertEquals(Set.of("start/b", "other/x"), paths(update.frontierAdded()));
        assertEquals(List.of(), update.frontierRemoved());
    }

    @Test
    void aCounterAdvancedHundredTimesInOneTickSendsOneSmallPayload() {
        sync.open(PLAYER, id("start"));
        flush(0);
        for (int i = 0; i < 100; i++) {
            add("start/a", 1);
        }

        List<ProgressUpdate> updates = flush(1);

        assertEquals(1, updates.size());
        ProgressUpdate update = updates.get(0);
        assertEquals(
                List.of(new QuestProgress(id("start/a"), false, List.of(new TaskCount("logs", 100)), List.of())),
                update.quests());
        assertNull(update.chapter());
        assertFalse(update.frontierReplaced());
        assertEquals(34, bytes(update));
    }

    @Test
    void completingAQuestSendsItAndTheFrontierChangeInEveryChapter() {
        sync.open(PLAYER, id("start"));
        flush(0);
        complete("start/a");
        complete("other/x");

        ProgressUpdate update = only(1);

        assertEquals(List.of(new QuestProgress(id("start/a"), true, List.of(), List.of())), update.quests());
        assertEquals(Set.of("start/b"), paths(update.frontierAdded()));
        assertEquals(Set.of("start/a", "other/x"), paths(update.frontierRemoved()));
    }

    @Test
    void aHiddenQuestJoinsTheFrontierAndASecretOneDoesNot() {
        quest("start/later", ", \"visibility\": \"secret\", \"dependencies\": [\"examplepack:start/c\"]");
        index = index();
        complete("start/a");
        complete("start/b");
        sync.open(PLAYER, id("start"));
        flush(0);
        complete("start/c");

        assertEquals(Set.of("start/hidden"), paths(only(1).frontierAdded()));
    }

    @Test
    void aTickWithoutChangesSendsNothing() {
        sync.open(PLAYER, id("start"));
        flush(0);
        add("other/x", 1);

        assertEquals(List.of(), flush(1));
        assertEquals(List.of(), flush(2));
    }

    @Test
    void claimsGoOnlyToThePlayerWhoClaimed() {
        store.join(TEAMMATE, PLAYER);
        complete("start/a");
        sync.open(PLAYER, id("start"));
        sync.open(TEAMMATE, id("start"));
        flush(0);
        RewardKey reward = new RewardKey(id("start/a"), "r");
        store.claims(TEAMMATE).claim(reward);
        events.claimed(TEAMMATE, reward);

        flush(1);

        assertEquals(
                List.of(new Sent(
                        TEAMMATE,
                        new ProgressUpdate(
                                null,
                                false,
                                List.of(new QuestProgress(id("start/a"), true, List.of(), List.of("r"))),
                                List.of(),
                                List.of()))),
                sent);
    }

    @Test
    void teammatesGetTheirTeamsChanges() {
        store.join(TEAMMATE, PLAYER);
        sync.open(PLAYER, id("start"));
        sync.open(TEAMMATE, id("other"));
        flush(0);
        add("start/a", 2);

        flush(1);

        assertEquals(List.of(PLAYER), sent.stream().map(Sent::player).toList());
    }

    @Test
    void switchingTeamsSendsTheNewTeamsProgress() {
        sync.open(PLAYER, id("start"));
        flush(0);
        new QuestStates(index, store, events).complete(OTHER_TEAM, index.indexOf(id("start/a")));
        store.join(PLAYER, OTHER_TEAM);

        ProgressUpdate update = only(1);

        assertEquals(id("start"), update.chapter());
        assertTrue(update.frontierReplaced());
        assertEquals(Set.of("start/a"), byPath(update).keySet());
        assertEquals(Set.of("start/b", "other/x"), paths(update.frontierAdded()));
    }

    @Test
    void aMergedTeamGetsItsWholeProgressAgain() {
        sync.open(PLAYER, id("start"));
        flush(0);
        new QuestStates(index, store, events).complete(OTHER_TEAM, index.indexOf(id("start/a")));
        store.merge(OTHER_TEAM, PLAYER);

        ProgressUpdate update = only(1);

        assertTrue(update.frontierReplaced());
        assertEquals(Set.of("start/a"), byPath(update).keySet());
    }

    @Test
    void aResetSendsTheWholeChapterAndFrontierAgain() {
        complete("start/a");
        sync.open(PLAYER, id("start"));
        flush(0);
        states().reset(PLAYER, index.indexOf(id("start/a")));

        ProgressUpdate update = only(1);

        assertEquals(id("start"), update.chapter());
        assertTrue(update.frontierReplaced());
        assertEquals(List.of(), update.quests());
        assertEquals(Set.of("start/a", "other/x"), paths(update.frontierAdded()));
    }

    @Test
    void aNewBookSendsEverythingAgain() {
        sync.open(PLAYER, id("start"));
        flush(0);
        index = index();
        add("start/a", 1);

        ProgressUpdate update = only(1);

        assertEquals(id("start"), update.chapter());
        assertTrue(update.frontierReplaced());
        assertEquals(Set.of("start/a"), byPath(update).keySet());
    }

    @Test
    void anotherChapterWaitsForTheOpenInterval() {
        sync.open(PLAYER, id("start"));
        flush(0);
        sync.open(PLAYER, id("other"));
        add("start/a", 1);

        assertEquals(
                id("start/a"),
                only(ProgressSync.OPEN_INTERVAL - 1).quests().get(0).quest());
        add("other/x", 1);
        ProgressUpdate update = only(ProgressSync.OPEN_INTERVAL);

        assertEquals(id("other"), update.chapter());
        assertFalse(update.frontierReplaced());
        assertEquals(Set.of("other/x"), byPath(update).keySet());
    }

    @Test
    void closingTheBookStopsQuestChangesButNotFrontierChanges() {
        sync.open(PLAYER, id("start"));
        flush(0);
        sync.open(PLAYER, null);
        flush(1);
        add("start/a", 1);
        assertEquals(List.of(), flush(2));
        complete("start/a");

        ProgressUpdate update = only(3);

        assertEquals(List.of(), update.quests());
        assertEquals(Set.of("start/b"), paths(update.frontierAdded()));
    }

    @Test
    void aChapterTheBookDoesntHaveHasNoQuests() {
        add("start/a", 1);
        sync.open(PLAYER, id("missing"));

        ProgressUpdate update = only(0);

        assertEquals(id("missing"), update.chapter());
        assertEquals(List.of(), update.quests());
    }

    @Test
    void aPlayerWhoLeftGetsNothing() {
        sync.open(PLAYER, id("start"));
        flush(0);
        sync.forget(PLAYER);
        add("start/a", 1);

        assertEquals(List.of(), flush(1));
    }

    @Test
    void anUpdateTooLargeForOnePayloadIsSplit() {
        String name = "q".repeat(3000);
        for (int i = 0; i < 400; i++) {
            quest("start/" + name + i, "");
        }
        index = index();
        for (int i = 0; i < 400; i++) {
            complete("start/" + name + i);
        }
        sync.open(PLAYER, id("start"));

        List<ProgressUpdate> updates = flush(0);

        assertTrue(updates.size() > 1, "payloads sent");
        assertEquals(id("start"), updates.get(0).chapter());
        assertTrue(updates.get(0).frontierReplaced());
        for (ProgressUpdate update : updates.subList(1, updates.size())) {
            assertNull(update.chapter());
            assertFalse(update.frontierReplaced());
        }
        for (ProgressUpdate update : updates) {
            assertTrue(bytes(update) <= ProgressSync.MAX_BYTES, "bytes in one payload");
        }
        assertEquals(
                400, updates.stream().mapToInt(update -> update.quests().size()).sum());
    }

    @Test
    void aTaskIdTooLongForAPayloadIsLeftOut() {
        String task = "t".repeat(ProgressUpdate.MAX_ID_LENGTH + 1);
        quests.put(
                id("start/long"),
                decode(
                        QUEST,
                        "{\"title\": \"long\", \"tasks\": [{\"id\": \"" + task
                                + "\", \"type\": \"examplepack:task\"}]}"));
        index = index();
        int quest = index.indexOf(id("start/long"));
        states().add(PLAYER, PLAYER, quest, index.quest(quest).tasks().getFirst(), 1);
        sync.open(PLAYER, id("start"));

        assertEquals(List.of(), only(0).quests());
    }

    @Test
    void sizeEstimatesExceedTheEncodedSizeOnlyByTheirLengthPrefixes() {
        // 3 bytes each in UTF-8, so the VarInt of 30,000 bytes takes 3 of its 5.
        String wide = "\u20ac".repeat(10000);
        QuestProgress quest =
                new QuestProgress(id("start/a"), true, List.of(new TaskCount(wide, Long.MAX_VALUE)), List.of(wide));
        ProgressUpdate empty = new ProgressUpdate(id("start"), true, List.of(), List.of(), List.of());

        // An id's length takes 1 byte of 5, and so does each list's. Long.MAX_VALUE takes 9 bytes of 10.
        assertEquals(4 + 3 * 4, ProgressSync.header(id("start")) - bytes(empty));
        assertEquals(
                4 + 4 + 2 + 1 + 4 + 2,
                ProgressSync.bytes(quest)
                        - (bytes(new ProgressUpdate(id("start"), true, List.of(quest), List.of(), List.of()))
                                - bytes(empty)));
        assertEquals(
                4,
                ProgressSync.bytes(id("start/a"))
                        - (bytes(new ProgressUpdate(id("start"), true, List.of(), List.of(id("start/a")), List.of()))
                                - bytes(empty)));
    }

    @Test
    void eachChangeIsSentOnce() {
        sync.open(PLAYER, id("start"));
        flush(0);
        complete("start/a");
        RewardKey reward = new RewardKey(id("start/a"), "r");
        store.claims(PLAYER).claim(reward);
        events.claimed(PLAYER, reward);
        flush(1);
        add("start/b", 1);

        ProgressUpdate update = only(2);

        assertEquals(
                List.of(new QuestProgress(id("start/b"), false, List.of(new TaskCount("logs", 1)), List.of())),
                update.quests());
        assertEquals(List.of(), update.frontierAdded());
        assertEquals(List.of(), update.frontierRemoved());
        assertEquals(List.of(), flush(3));
    }

    @Test
    void aQuestTooLargeForAPayloadIsLeftOut() {
        String task = "t".repeat(ProgressUpdate.MAX_ID_LENGTH - 2);
        StringBuilder tasks = new StringBuilder();
        for (int i = 0; i < 11; i++) {
            tasks.append(i == 0 ? "" : ", ")
                    .append("{\"id\": \"")
                    .append(task, i, task.length())
                    .append(i)
                    .append("\", \"type\": \"examplepack:task\"}");
        }
        quests.put(id("start/huge"), decode(QUEST, "{\"title\": \"huge\", \"tasks\": [" + tasks + "]}"));
        index = index();
        for (Entry<?> entry : index.quest(index.indexOf(id("start/huge"))).tasks()) {
            states().add(PLAYER, PLAYER, index.indexOf(id("start/huge")), entry, 1);
        }
        complete("start/a");
        sync.open(PLAYER, id("start"));

        assertEquals(Set.of("start/a"), byPath(only(0)).keySet());
    }

    @Test
    void aHiddenQuestRevealedAgainArrivesWithItsCounts() {
        complete("start/a");
        complete("start/b");
        complete("start/c");
        add("start/hidden", 2);
        states().reset(PLAYER, index.indexOf(id("start/c")));
        sync.open(PLAYER, id("start"));
        flush(0);
        complete("start/c");

        ProgressUpdate update = only(1);

        assertEquals(Set.of("start/hidden"), paths(update.frontierAdded()));
        assertEquals(
                new QuestProgress(id("start/hidden"), false, List.of(new TaskCount("logs", 2)), List.of()),
                byPath(update).get("start/hidden"));
    }
}
