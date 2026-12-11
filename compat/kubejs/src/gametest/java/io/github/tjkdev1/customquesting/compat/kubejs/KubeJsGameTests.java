package io.github.tjkdev1.customquesting.compat.kubejs;

import static io.github.tjkdev1.customquesting.gametest.TestBooks.decode;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;
import dev.latvian.mods.kubejs.core.MinecraftServerKJS;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.admin.QuestAdmin;
import io.github.tjkdev1.customquesting.gametest.TestBooks;
import io.github.tjkdev1.customquesting.gametest.TestPlayers;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestEvents;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.progress.RewardClaims;
import io.github.tjkdev1.customquesting.progress.RewardKey;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

// The NeoForge module registers these only when KubeJS is loaded, and copies src/gametest/kubejs into the game
// directory of that run. The tests subscribe to the server's quest events, so they run in a batch of their own.
public final class KubeJsGameTests {
    private static final String BATCH = "customquesting_kubejs";
    private static final String RECORDED = "customquesting_gametest";
    private static final ResourceLocation CHAPTER =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest_kubejs");
    private static final ResourceLocation QUEST = id("quest");
    private static final ResourceLocation TRIGGER = id("trigger");

    private KubeJsGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(
                test(emptyStructure, "scriptseeseachevent", KubeJsGameTests::scriptSeesEachEvent),
                test(emptyStructure, "functionscompleteandreset", KubeJsGameTests::functionsCompleteAndReset),
                test(emptyStructure, "scriptcallsfunctions", KubeJsGameTests::scriptCallsFunctions));
    }

    private static TestFunction test(String emptyStructure, String name, Consumer<GameTestHelper> body) {
        return new TestFunction(BATCH, BATCH + "." + name, emptyStructure, 100, 0L, true, body);
    }

    // The quest's one task completes it, and its auto reward is claimed for the online player. Then a function resets
    // and completes it.
    private static void scriptSeesEachEvent(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "kubejs-events"));
        UUID team = player.getUUID();
        RewardClaims claims = new RewardClaims(server, () -> index);
        CompoundTag data = ((MinecraftServerKJS) server).kjs$getPersistentData();
        data.remove(RECORDED);
        QuestEvents.INSTANCE.subscribe(claims);
        try {
            QuestStates.of(server, index)
                    .add(
                            team,
                            player.getUUID(),
                            index.indexOf(QUEST),
                            index.quest(index.indexOf(QUEST)).tasks().get(0),
                            1);
            QuestFunctions functions = new QuestFunctions(() -> index);
            functions.reset(player, QUEST);
            functions.complete(player, QUEST);
            // The reset and the second completion came from functions, so no player acted. A claim always has one.
            String acted = " " + team + " " + QUEST + " kubejs-events [kubejs-events]";
            String admin = " " + team + " " + QUEST + " none [kubejs-events]";
            helper.assertValueEqual(
                    data.getString(RECORDED).lines().toList(),
                    List.of(
                            "started" + acted,
                            "progress check 1" + acted,
                            "completed" + acted,
                            "claimed diamonds" + acted,
                            "reset" + admin,
                            "completed" + admin,
                            "claimed diamonds" + acted),
                    "the lines the script recorded");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(claims);
            data.remove(RECORDED);
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // Completing again after the reset gives the auto reward again, so the reset cleared the claim.
    private static void functionsCompleteAndReset(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        RewardClaims claims = new RewardClaims(server, () -> index);
        QuestFunctions functions = new QuestFunctions(() -> index);
        QuestEvents.INSTANCE.subscribe(claims);
        try {
            QuestStates states = QuestStates.of(server, index);
            functions.complete(player, QUEST);
            helper.assertTrue(states.isComplete(player.getUUID(), index.indexOf(QUEST)), "Expected the quest complete");
            helper.assertValueEqual(player.getInventory().countItem(Items.DIAMOND), 1, "the diamonds after one");

            functions.resetTeam(server, player.getUUID(), QUEST);
            helper.assertFalse(states.isComplete(player.getUUID(), index.indexOf(QUEST)), "the quest is complete");
            helper.assertFalse(
                    ProgressStore.get(server).claims(player.getUUID()).isClaimed(new RewardKey(QUEST, "diamonds")),
                    "the reward is still claimed");

            functions.completeTeam(server, player.getUUID(), QUEST);
            helper.assertValueEqual(player.getInventory().countItem(Items.DIAMOND), 2, "the diamonds after two");
            try {
                functions.complete(player, id("missing"));
                helper.fail("Completed a quest that isn't in the book");
            } catch (IllegalArgumentException expected) {
                // Scripts see the message in the KubeJS log.
            }
        } finally {
            QuestEvents.INSTANCE.unsubscribe(claims);
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // The script completes the target when the trigger starts, and resets it when the trigger resets. The target is in
    // the book under kubejs/data, so the binding finds it in the server's own index.
    private static void scriptCallsFunctions(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        QuestIndex live = CustomQuesting.index();
        int target = live.indexOf(ResourceLocation.fromNamespaceAndPath("kubejs_gametest", "functions/target"));
        helper.assertTrue(target >= 0, "Expected the target quest in the server's index");
        ServerPlayer player = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "kubejs-functions"));
        try {
            QuestStates.of(server, index)
                    .add(
                            player.getUUID(),
                            player.getUUID(),
                            index.indexOf(TRIGGER),
                            index.quest(index.indexOf(TRIGGER)).tasks().get(0),
                            1);
            QuestStates states = QuestStates.of(server, live);
            helper.assertTrue(
                    states.isComplete(player.getUUID(), target), "Expected the script to complete the target");

            QuestAdmin.reset(server, index, player.getUUID(), index.indexOf(TRIGGER));
            helper.assertFalse(states.isComplete(player.getUUID(), target), "the target is complete after the reset");
        } finally {
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    private static QuestIndex index() {
        Codec<Quest> codec = Quest.codec(CustomQuesting.taskTypes(), CustomQuesting.rewardTypes(), false);
        return new QuestIndex(
                TestBooks.books(),
                Map.of(CHAPTER, decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"KubeJS\"}")),
                Map.of(
                        QUEST,
                        decode(
                                codec,
                                "{\"title\": \"Quest\", \"claim\": \"auto\", \"tasks\": [{\"id\": \"check\", \"type\":"
                                        + " \"customquesting:checkmark\"}], \"rewards\": [{\"id\": \"diamonds\","
                                        + " \"type\": \"customquesting:item\", \"item\": {\"id\":"
                                        + " \"minecraft:diamond\"}, \"count\": 1}]}"),
                        TRIGGER,
                        decode(
                                codec,
                                "{\"title\": \"Trigger\", \"tasks\": [{\"id\": \"check\", \"type\":"
                                        + " \"customquesting:checkmark\"}]}")),
                List.of());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest_kubejs/" + path);
    }
}
