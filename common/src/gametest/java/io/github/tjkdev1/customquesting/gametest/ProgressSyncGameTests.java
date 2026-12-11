package io.github.tjkdev1.customquesting.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.network.ProgressUpdate;
import io.github.tjkdev1.customquesting.network.ProgressUpdate.QuestProgress;
import io.github.tjkdev1.customquesting.network.ProgressUpdate.TaskCount;
import io.github.tjkdev1.customquesting.progress.ProgressSync;
import io.github.tjkdev1.customquesting.progress.QuestEvents;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// Each loader registers these through a @GameTestGenerator method and passes its empty structure. The tests subscribe
// to the server's quest events, so they run in a batch of their own.
public final class ProgressSyncGameTests {
    private static final String BATCH = "customquesting_progress_sync";
    private static final ResourceLocation CHAPTER = id("sync");
    private static final ResourceLocation FIRST = id("sync/first");
    private static final ResourceLocation SECOND = id("sync/second");

    private ProgressSyncGameTests() {}

    // openChannels lets a test player receive the mod's payloads, as a client with the mod would.
    public static List<TestFunction> create(String emptyStructure, Consumer<ServerPlayer> openChannels) {
        return List.of(
                test(
                        emptyStructure,
                        "openingachaptersendsitsprogress",
                        helper -> openingAChapterSendsItsProgress(helper, openChannels)),
                test(
                        emptyStructure,
                        "progresssendsonlythechanges",
                        helper -> progressSendsOnlyTheChanges(helper, openChannels)),
                test(
                        emptyStructure,
                        "switchingteamssendsthenewteamsprogress",
                        helper -> switchingTeamsSendsTheNewTeamsProgress(helper, openChannels)));
    }

    private static TestFunction test(String emptyStructure, String name, Consumer<GameTestHelper> body) {
        return new TestFunction(BATCH, "progresssync." + name, emptyStructure, 100, 0L, true, body);
    }

    private static void openingAChapterSendsItsProgress(GameTestHelper helper, Consumer<ServerPlayer> openChannels) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        openChannels.accept(player);
        ProgressSync sync = new ProgressSync(server, () -> index);
        QuestEvents.INSTANCE.subscribe(sync);
        try {
            QuestStates.of(server, index)
                    .add(player.getUUID(), player.getUUID(), index.indexOf(FIRST), ready(index), 1);
            sync.open(player.getUUID(), CHAPTER);
            sync.flush(server.getTickCount());

            helper.assertValueEqual(
                    updates(player),
                    List.of(new ProgressUpdate(
                            CHAPTER,
                            true,
                            List.of(new QuestProgress(FIRST, false, List.of(new TaskCount("ready", 1)), List.of())),
                            List.of(FIRST),
                            List.of())),
                    "the updates sent");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(sync);
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    private static void progressSendsOnlyTheChanges(GameTestHelper helper, Consumer<ServerPlayer> openChannels) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        openChannels.accept(player);
        ProgressSync sync = new ProgressSync(server, () -> index);
        QuestEvents.INSTANCE.subscribe(sync);
        try {
            sync.open(player.getUUID(), CHAPTER);
            sync.flush(server.getTickCount());
            updates(player);
            QuestStates states = QuestStates.of(server, index);
            for (Entry<?> task : index.quest(index.indexOf(FIRST)).tasks()) {
                states.add(player.getUUID(), player.getUUID(), index.indexOf(FIRST), task, 1);
            }
            sync.flush(server.getTickCount());

            helper.assertValueEqual(
                    updates(player),
                    List.of(new ProgressUpdate(
                            null,
                            false,
                            List.of(new QuestProgress(FIRST, true, List.of(), List.of())),
                            List.of(SECOND),
                            List.of(FIRST))),
                    "the updates sent");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(sync);
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    private static void switchingTeamsSendsTheNewTeamsProgress(
            GameTestHelper helper, Consumer<ServerPlayer> openChannels) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        ServerPlayer other = TestPlayers.join(server);
        openChannels.accept(player);
        ProgressSync sync = new ProgressSync(server, () -> index);
        QuestEvents.INSTANCE.subscribe(sync);
        try {
            sync.open(player.getUUID(), CHAPTER);
            sync.flush(server.getTickCount());
            updates(player);
            QuestStates.of(server, index).complete(other.getUUID(), index.indexOf(FIRST));
            TeamChanges.of(server).joined(player.getUUID(), other.getUUID());
            sync.flush(server.getTickCount());

            helper.assertValueEqual(
                    updates(player),
                    List.of(new ProgressUpdate(
                            CHAPTER,
                            true,
                            List.of(new QuestProgress(FIRST, true, List.of(), List.of())),
                            List.of(SECOND),
                            List.of())),
                    "the updates sent");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(sync);
            TestPlayers.leave(player);
            TestPlayers.leave(other);
        }
        helper.succeed();
    }

    // The progress updates sent to the player since the last call.
    private static List<ProgressUpdate> updates(ServerPlayer player) {
        List<ProgressUpdate> updates = new ArrayList<>();
        for (Object message : TestPlayers.received(player)) {
            if (message instanceof ClientboundCustomPayloadPacket packet
                    && packet.payload() instanceof ProgressUpdate update) {
                updates.add(update);
            }
        }
        return updates;
    }

    private static Entry<?> ready(QuestIndex index) {
        return index.quest(index.indexOf(FIRST)).tasks().getFirst();
    }

    private static QuestIndex index() {
        Codec<Quest> codec = Quest.codec(CustomQuesting.taskTypes(), CustomQuesting.rewardTypes(), false);
        // A checkmark is done at a count of 1, so a quest with two is in progress after one.
        String task = ", \"tasks\": [{\"id\": \"ready\", \"type\": \"customquesting:checkmark\"},"
                + " {\"id\": \"set\", \"type\": \"customquesting:checkmark\"}]";
        return new QuestIndex(
                Map.of(id("book"), decode(Book.CODEC, "{\"format\": 1}")),
                Map.of(CHAPTER, decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Sync\"}")),
                Map.of(
                        FIRST, decode(codec, "{\"title\": \"First\"" + task + "}"),
                        SECOND,
                                decode(
                                        codec,
                                        "{\"title\": \"Second\", \"dependencies\": [\"" + FIRST + "\"]" + task + "}")),
                List.of());
    }

    private static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest_" + path);
    }
}
