package io.github.tjkdev1.customquesting.gametest;

import com.mojang.serialization.Codec;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.task.Submissions;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

// Each loader registers these through a @GameTestGenerator method and passes its empty structure. Each test migrates
// the server's progress to this book, which a login in another test would undo, so each runs in a batch of its own.
// Without consume, a task is checked at the end of a tick, so those tests wait two ticks. A real client's connection
// calls doTick every tick; a test player's isn't ticked, so the tests call it.
public final class SubmissionGameTests {
    private static final String BATCH = "customquesting_submissions_";
    private static final ResourceLocation HOLD = id("submissions/hold");
    private static final ResourceLocation HAND_IN = id("submissions/hand_in");
    private static final ResourceLocation NEXT = id("submissions/next");
    private static final Codec<Quest> QUEST = Quest.codec(CustomQuesting.taskTypes(), new TypeRegistry<>(), false);
    // Built once: a second index would migrate the progress again.
    private static final QuestIndex INDEX = new QuestIndex(
            TestBooks.books(),
            Map.of(id("submissions"), TestBooks.decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Submissions\"}")),
            Map.of(
                    HOLD,
                    quest("{\"title\": \"Hold\", \"tasks_required\": \"any\", \"tasks\": [{\"id\": \"stone\", \"type\":"
                            + " \"customquesting:item\", \"item\": {\"id\": \"minecraft:stone\"}, \"count\": 3},"
                            + " {\"id\": \"levels\", \"type\": \"customquesting:xp\", \"levels\": 5}]}"),
                    HAND_IN,
                    quest("{\"title\": \"Hand in\", \"tasks\": [{\"id\": \"dirt\", \"type\": \"customquesting:item\","
                            + " \"item\": {\"id\": \"minecraft:dirt\"}, \"count\": 5, \"consume\": true, \"from\":"
                            + " [\"inventory\", \"examplepack:backpack\"]}, {\"id\": \"levels\", \"type\":"
                            + " \"customquesting:xp\", \"levels\": 3, \"consume\": true}]}"),
                    NEXT,
                    quest("{\"title\": \"Next\", \"dependencies\": [\"" + HAND_IN + "\"], \"tasks_required\": \"any\","
                            + " \"tasks\": [{\"id\": \"dirt\", \"type\": \"customquesting:item\", \"item\": {\"id\":"
                            + " \"minecraft:dirt\"}}, {\"id\": \"more\", \"type\": \"customquesting:item\", \"item\":"
                            + " {\"id\": \"minecraft:dirt\"}, \"consume\": true}]}")),
            List.of());

    private SubmissionGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(
                test(emptyStructure, "itemtaskcompleteswhentheinventoryholdsthecount", (helper, player) -> {
                    give(player, 2);
                    helper.startSequence()
                            .thenExecuteAfter(2, () -> {
                                assertComplete(helper, player, HOLD, false);
                                give(player, 1);
                            })
                            .thenExecuteAfter(2, () -> {
                                assertComplete(helper, player, HOLD, true);
                                helper.assertValueEqual(player.getInventory().countItem(Items.STONE), 3, "the stone");
                                TestPlayers.leave(player);
                            })
                            .thenSucceed();
                }),
                test(emptyStructure, "xptaskcompleteswhentheplayerhasthelevels", (helper, player) -> {
                    player.setExperienceLevels(4);
                    player.doTick();
                    helper.startSequence()
                            .thenExecuteAfter(2, () -> {
                                assertComplete(helper, player, HOLD, false);
                                player.giveExperienceLevels(1);
                                player.doTick();
                            })
                            .thenExecuteAfter(2, () -> {
                                assertComplete(helper, player, HOLD, true);
                                helper.assertValueEqual(player.experienceLevel, 5, "the levels");
                                TestPlayers.leave(player);
                            })
                            .thenSucceed();
                }),
                test(emptyStructure, "aspectatorstasksarecheckedwhentheplayerleavesspectatormode", (helper, player) -> {
                    player.setGameMode(GameType.SPECTATOR);
                    // Without doTick, the level change itself marks nothing; only the start does.
                    player.setExperienceLevels(5);
                    helper.startSequence()
                            .thenExecuteAfter(2, () -> {
                                assertComplete(helper, player, HOLD, false);
                                player.setGameMode(GameType.SURVIVAL);
                            })
                            .thenExecuteAfter(2, () -> {
                                assertComplete(helper, player, HOLD, true);
                                TestPlayers.leave(player);
                            })
                            .thenSucceed();
                }),
                test(emptyStructure, "handinstakeonlythefullamount", (helper, player) -> {
                    QuestStates states = QuestStates.of(player.server, INDEX);
                    player.getInventory().add(new ItemStack(Items.DIRT, 4));
                    player.setExperienceLevels(2);
                    Submissions.handIn(player, INDEX, states, HAND_IN, "dirt");
                    Submissions.handIn(player, INDEX, states, HAND_IN, "levels");
                    helper.assertValueEqual(
                            player.getInventory().countItem(Items.DIRT), 4, "the dirt after too little");
                    helper.assertValueEqual(player.experienceLevel, 2, "the levels after too few");

                    player.getInventory().add(new ItemStack(Items.DIRT, 3));
                    player.setExperienceLevels(7);
                    Submissions.handIn(player, INDEX, states, HAND_IN, "dirt");
                    Submissions.handIn(player, INDEX, states, HAND_IN, "levels");
                    helper.assertValueEqual(player.getInventory().countItem(Items.DIRT), 2, "the dirt left");
                    helper.assertValueEqual(player.experienceLevel, 4, "the levels left");
                    assertComplete(helper, player, HAND_IN, true);
                    // Next's task without consume starts now, and the player still holds dirt.
                    helper.startSequence()
                            .thenExecuteAfter(2, () -> {
                                assertComplete(helper, player, NEXT, true);
                                TestPlayers.leave(player);
                            })
                            .thenSucceed();
                }),
                test(emptyStructure, "handinsthequestortaskdoesntallowarerejected", (helper, player) -> {
                    QuestStates states = QuestStates.of(player.server, INDEX);
                    player.getInventory().add(new ItemStack(Items.DIRT, 64));
                    player.getInventory().add(new ItemStack(Items.STONE, 64));
                    Submissions.handIn(player, INDEX, states, NEXT, "more");
                    Submissions.handIn(player, INDEX, states, HOLD, "stone");
                    Submissions.handIn(player, INDEX, states, HAND_IN, "missing");
                    Submissions.handIn(player, INDEX, states, id("submissions/missing"), "dirt");
                    player.setGameMode(GameType.SPECTATOR);
                    Submissions.handIn(player, INDEX, states, HAND_IN, "dirt");
                    player.setGameMode(GameType.SURVIVAL);
                    player.setHealth(0);
                    Submissions.handIn(player, INDEX, states, HAND_IN, "dirt");
                    player.setHealth(player.getMaxHealth());

                    helper.assertValueEqual(player.getInventory().countItem(Items.DIRT), 64, "the dirt");
                    helper.assertValueEqual(player.getInventory().countItem(Items.STONE), 64, "the stone");
                    helper.assertValueEqual(
                            ProgressStore.get(player.server)
                                    .team(player.getUUID())
                                    .count(NEXT, "more"),
                            0L,
                            "the locked quest's count");
                    helper.assertValueEqual(
                            ProgressStore.get(player.server)
                                    .team(player.getUUID())
                                    .count(HAND_IN, "dirt"),
                            0L,
                            "the count after a spectator's and a dead player's hand-ins");
                    TestPlayers.leave(player);
                    helper.succeed();
                }));
    }

    // body runs after the player joins and this book's tasks start for them.
    private static TestFunction test(
            String emptyStructure, String name, BiConsumer<GameTestHelper, ServerPlayer> body) {
        return new TestFunction(BATCH + name, "submissions." + name, emptyStructure, 100, 0L, true, helper -> {
            ServerPlayer player = TestPlayers.join(helper.getLevel().getServer());
            QuestStates.of(player.server, INDEX).loggedIn(player.getUUID(), player.getUUID());
            body.accept(helper, player);
        });
    }

    // Sends the change through the inventory menu, as the player's next tick would.
    private static void give(ServerPlayer player, int stone) {
        player.getInventory().add(new ItemStack(Items.STONE, stone));
        player.containerMenu.broadcastChanges();
    }

    private static void assertComplete(
            GameTestHelper helper, ServerPlayer player, ResourceLocation quest, boolean complete) {
        helper.assertValueEqual(
                ProgressStore.get(player.server).team(player.getUUID()).isComplete(quest),
                complete,
                quest + " complete");
    }

    private static Quest quest(String json) {
        return TestBooks.decode(QUEST, json);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("gametest", path);
    }
}
