package io.github.tjkdev1.customquesting.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.progress.RewardClaims;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.CounterTask;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.task.EventSource;
import io.github.tjkdev1.customquesting.task.TaskShape;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

// Each loader registers these through a @GameTestGenerator method, with its empty structure and the way it makes fake
// players.
public final class TaskShapeGameTests {
    // The test migrates the server's progress to its own book, which a login in another test would undo. It runs in a
    // batch of its own.
    private static final String BATCH = "customquesting_taskshapes";
    private static final ResourceLocation STONE = ResourceLocation.withDefaultNamespace("stone");
    // The test events are block ids.
    private static final EventSource<ResourceLocation> BLOCKS = new EventSource<>(block -> block);
    private static final Codec<Quest> QUEST;

    static {
        TypeRegistry<TaskType<?>> types = new TypeRegistry<>();
        types.register(new TaskType<>(
                ResourceLocation.fromNamespaceAndPath("gametest", "mine"),
                CounterTask.codec(Fields.required("block", ResourceLocation.CODEC)),
                new TaskShape.Counter<>(BLOCKS, ResourceLocation::equals),
                false,
                List.of()));
        QUEST = Quest.codec(types, new TypeRegistry<>(), false);
    }

    private TaskShapeGameTests() {}

    public static List<TestFunction> create(
            String emptyStructure, BiFunction<ServerLevel, GameProfile, ServerPlayer> fakePlayers) {
        return List.of(
                new TestFunction(
                        BATCH,
                        "taskshapes.countertaskcompletesandleavesthefrontier",
                        emptyStructure,
                        100,
                        0L,
                        true,
                        helper -> counterTaskCompletesAndLeavesTheFrontier(helper, fakePlayers)),
                new TestFunction(
                        BATCH,
                        "taskshapes.fakeplayerwithitsownuuidcountsfornoone",
                        emptyStructure,
                        100,
                        0L,
                        true,
                        helper -> fakePlayerWithItsOwnUuidCountsForNoOne(helper, fakePlayers)),
                new TestFunction(
                        BATCH,
                        "taskshapes.claimbeforethereloadhookkeepscounting",
                        emptyStructure,
                        100,
                        0L,
                        true,
                        TaskShapeGameTests::claimBeforeTheReloadHookKeepsCounting));
    }

    // Quest a needs two stone blocks from a player. Quest b counts them from fake players too.
    private static void counterTaskCompletesAndLeavesTheFrontier(
            GameTestHelper helper, BiFunction<ServerLevel, GameProfile, ServerPlayer> fakePlayers) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer player = TestPlayers.join(server);
        UUID team = player.getUUID();
        ProgressStore store = ProgressStore.get(server);
        QuestIndex index = index();
        QuestStates states = QuestStates.of(server, index);
        states.loggedIn(team, team);
        int a = index.indexOf(id("start/a"));
        int b = index.indexOf(id("start/b"));
        ServerPlayer fake = fakePlayers.apply(helper.getLevel(), new GameProfile(team, "[Block Breaker]"));

        player.setGameMode(GameType.SPECTATOR);
        BLOCKS.fire(player, STONE);
        player.setGameMode(GameType.SURVIVAL);
        BLOCKS.fire(fake, STONE);
        helper.assertValueEqual(
                store.team(team).count(id("start/a"), "stone"), 0L, "count from a spectator and a fake");
        helper.assertTrue(states.isComplete(team, b), "Expected the automation task to count the fake player");
        BLOCKS.fire(player, STONE);
        BLOCKS.fire(player, STONE);

        helper.assertTrue(states.isComplete(team, a), "Expected the counter task to complete its quest");
        helper.assertFalse(states.frontier(team).contains(a), "Expected the quest to leave the frontier");
        TestPlayers.leave(player);
        helper.succeed();
    }

    // Immersive Engineering and Oritech machines act through a fake player with the mod's UUID or a random one, and
    // don't record who placed them.
    private static void fakePlayerWithItsOwnUuidCountsForNoOne(
            GameTestHelper helper, BiFunction<ServerLevel, GameProfile, ServerPlayer> fakePlayers) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer owner = TestPlayers.join(server);
        UUID team = owner.getUUID();
        QuestIndex index = index();
        QuestStates states = QuestStates.of(server, index);
        states.loggedIn(team, team);
        ServerPlayer machine = fakePlayers.apply(helper.getLevel(), new GameProfile(UUID.randomUUID(), "[Machine]"));

        BLOCKS.fire(machine, STONE);

        helper.assertFalse(
                states.isComplete(team, index.indexOf(id("start/b"))),
                "Expected a fake player without its owner's UUID to count for no one");
        TestPlayers.leave(owner);
        helper.succeed();
    }

    // During /reload the index is swapped one server task before the reload hook runs, and a claim or respawn in
    // between reaches the new index first.
    private static void claimBeforeTheReloadHookKeepsCounting(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer player = TestPlayers.join(server);
        UUID team = player.getUUID();
        QuestStates.of(server, index()).loggedIn(team, team);
        QuestIndex reloaded = index();

        new RewardClaims(server, () -> reloaded).claimAuto(player);
        QuestStates states = QuestStates.of(server, reloaded);
        BLOCKS.fire(player, STONE);
        BLOCKS.fire(player, STONE);

        helper.assertTrue(
                states.isComplete(team, reloaded.indexOf(id("start/a"))),
                "Expected the counter task to count after the reload");
        TestPlayers.leave(player);
        helper.succeed();
    }

    private static QuestIndex index() {
        return new QuestIndex(
                TestBooks.books(),
                Map.of(id("start"), TestBooks.decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Start\"}")),
                Map.of(
                        id("start/a"),
                        TestBooks.decode(
                                QUEST,
                                "{\"title\": \"a\", \"tasks\": [{\"id\": \"stone\", \"type\": \"gametest:mine\","
                                        + " \"block\": \"minecraft:stone\", \"count\": 2}]}"),
                        id("start/b"),
                        TestBooks.decode(
                                QUEST,
                                "{\"title\": \"b\", \"tasks\": [{\"id\": \"stone\", \"type\": \"gametest:mine\","
                                        + " \"block\": \"minecraft:stone\", \"automation\": true}]}")),
                List.of());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("gametest", path);
    }
}
