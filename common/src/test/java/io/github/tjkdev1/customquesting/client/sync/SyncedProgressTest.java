package io.github.tjkdev1.customquesting.client.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.network.OpenChapter;
import io.github.tjkdev1.customquesting.network.ProgressUpdate;
import io.github.tjkdev1.customquesting.network.ProgressUpdate.QuestProgress;
import io.github.tjkdev1.customquesting.network.ProgressUpdate.TaskCount;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestState;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import org.junit.jupiter.api.Test;

class SyncedProgressTest {
    private static final ResourceLocation START = id("start");
    private static final Quest QUEST;

    static {
        TypeRegistry<RewardType<?>> rewards = new TypeRegistry<>();
        rewards.register(new RewardType<>(id("reward"), MapCodec.unit(Unit.INSTANCE), false, List.of()));
        QUEST = Quest.codec(new TypeRegistry<>(), rewards, false)
                .parse(
                        JsonOps.INSTANCE,
                        JsonParser.parseString("{\"title\": \"q\", \"rewards\": [{\"id\": \"r\", \"type\": "
                                + "\"examplepack:reward\"}, {\"id\": \"s\", \"type\": \"examplepack:reward\"}]}"))
                .getOrThrow();
    }

    private final List<OpenChapter> sent = new ArrayList<>();
    private final SyncedProgress progress = new SyncedProgress(sent::add);

    SyncedProgressTest() {
        progress.open(START);
        sent.clear();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("examplepack", path);
    }

    private static QuestProgress complete(String path, String... claimed) {
        return new QuestProgress(id(path), true, List.of(), List.of(claimed));
    }

    private static QuestProgress started(String path, long logs) {
        return new QuestProgress(id(path), false, List.of(new TaskCount("logs", logs)), List.of());
    }

    @Test
    void eachQuestGetsItsStateFromTheChapterAndTheFrontier() {
        progress.receive(new ProgressUpdate(
                START,
                true,
                List.of(complete("start/done", "r", "s"), complete("start/unclaimed", "r"), started("start/going", 4)),
                List.of(id("start/going"), id("start/open"), id("other/x")),
                List.of()));

        assertEquals(Optional.of(START), progress.chapter());
        assertEquals(QuestState.COMPLETE, progress.state(id("start/done"), QUEST));
        assertEquals(QuestState.UNCLAIMED, progress.state(id("start/unclaimed"), QUEST));
        assertEquals(QuestState.IN_PROGRESS, progress.state(id("start/going"), QUEST));
        assertEquals(QuestState.AVAILABLE, progress.state(id("start/open"), QUEST));
        assertEquals(QuestState.LOCKED, progress.state(id("start/later"), QUEST));
        assertEquals(4, progress.count(id("start/going"), "logs"));
        assertEquals(0, progress.count(id("start/going"), "planks"));
        assertEquals(0, progress.count(id("start/open"), "logs"));
        assertTrue(progress.isOnFrontier(id("other/x")));
    }

    @Test
    void changesReplaceTheirQuestsAndEditTheFrontier() {
        progress.receive(new ProgressUpdate(
                START, true, List.of(started("start/a", 1)), List.of(id("start/a"), id("other/x")), List.of()));
        progress.receive(new ProgressUpdate(
                null, false, List.of(complete("start/a")), List.of(id("start/b")), List.of(id("start/a"))));

        assertEquals(QuestState.UNCLAIMED, progress.state(id("start/a"), QUEST));
        assertEquals(0, progress.count(id("start/a"), "logs"));
        assertEquals(QuestState.AVAILABLE, progress.state(id("start/b"), QUEST));
        assertTrue(progress.isOnFrontier(id("other/x")));
    }

    @Test
    void anotherChapterAndANewFrontierStartOver() {
        progress.receive(new ProgressUpdate(
                START, true, List.of(started("start/a", 1)), List.of(id("start/a"), id("other/x")), List.of()));
        progress.receive(new ProgressUpdate(id("other"), true, List.of(), List.of(id("other/y")), List.of()));

        assertEquals(Optional.of(id("other")), progress.chapter());
        assertEquals(QuestState.LOCKED, progress.state(id("other/x"), QUEST));
        assertEquals(QuestState.AVAILABLE, progress.state(id("other/y"), QUEST));
        assertFalse(progress.isOnFrontier(id("start/a")));
    }

    @Test
    void aQuestOutsideTheHeldChapterHasNoState() {
        progress.receive(new ProgressUpdate(START, true, List.of(), List.of(), List.of()));

        assertThrows(IllegalArgumentException.class, () -> progress.state(id("other/x"), QUEST));
    }

    @Test
    void theServerHearsOnlyOfAnotherChapterOrClosing() {
        SyncedProgress fresh = new SyncedProgress(sent::add);
        fresh.open(START);
        fresh.open(START);
        fresh.close();
        fresh.close();
        fresh.open(START);
        fresh.open(id("other"));

        assertEquals(
                List.of(
                        new OpenChapter(START),
                        new OpenChapter(null),
                        new OpenChapter(START),
                        new OpenChapter(id("other"))),
                sent);
    }

    @Test
    void progressLastsFromTheFirstManifestUntilTheClientLeaves() {
        ProgressUpdate update = new ProgressUpdate(START, true, List.of(), List.of(id("start/a")), List.of());
        SyncedProgress.disconnected();
        SyncedProgress.handle(update);
        assertEquals(Optional.empty(), SyncedProgress.current());

        SyncedProgress.connected(sent::add);
        SyncedProgress current = SyncedProgress.current().orElseThrow();
        SyncedProgress.handle(update);
        SyncedProgress.connected(sent::add);

        assertEquals(Optional.of(current), SyncedProgress.current());
        assertTrue(current.isOnFrontier(id("start/a")));
        SyncedProgress.disconnected();
        assertEquals(Optional.empty(), SyncedProgress.current());
    }

    @Test
    void anUpdateArrivingAfterClosingKeepsOnlyItsFrontierChanges() {
        progress.close();
        progress.receive(
                new ProgressUpdate(START, true, List.of(started("start/a", 1)), List.of(id("start/a")), List.of()));

        assertEquals(Optional.empty(), progress.chapter());
        assertTrue(progress.isOnFrontier(id("start/a")));
    }

    @Test
    void closingDropsTheChapterButKeepsTheFrontier() {
        progress.open(START);
        progress.receive(
                new ProgressUpdate(START, true, List.of(started("start/a", 1)), List.of(id("start/a")), List.of()));

        progress.close();

        assertEquals(Optional.empty(), progress.chapter());
        assertTrue(progress.isOnFrontier(id("start/a")));
    }
}
