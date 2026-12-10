package io.github.tjkdev1.customquesting.gametest;

import static io.github.tjkdev1.customquesting.gametest.TestTasks.assertProgress;
import static io.github.tjkdev1.customquesting.gametest.TestTasks.start;

import com.mojang.authlib.GameProfile;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.TestTasks.CriterionTestTask;
import io.github.tjkdev1.customquesting.task.CriterionTaskTracker;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

// Each loader registers these through a @GameTestGenerator method and passes the id of its own empty structure.
public final class CriterionTaskGameTests {
    private static final String BATCH = "customquesting";
    // A reload reloads every online player's advancements, so that test runs in a batch of its own.
    private static final String RELOAD_BATCH = "customquesting_reload";
    private static final String ANY_FOOD = "{\"trigger\": \"minecraft:consume_item\"}";

    private CriterionTaskGameTests() {}

    // automatedCount is what one event from a fake player adds to a task with automation: 1 on Fabric, where a fake
    // player with its owner's UUID shares the owner's PlayerAdvancements, and 0 on NeoForge, where it has its own.
    public static List<TestFunction> create(
            String emptyStructure, BiFunction<ServerLevel, GameProfile, ServerPlayer> fakePlayers, int automatedCount) {
        return List.of(
                test(emptyStructure, "taskcountsmatchingtriggersuntilcomplete", player -> {
                    CriterionTestTask task = start(player, "eat_bread", """
                            {"trigger": "minecraft:consume_item", "conditions": {"item": {"items": "minecraft:bread"}}}
                            """, 2);
                    eat(player, Items.APPLE.getDefaultInstance());
                    assertProgress(player, task, 0);
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(player, task, 1);
                    eat(player, Items.BREAD.getDefaultInstance());
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(player, task, 2);
                    return player;
                }),
                // Each member listens on their own advancements, and an event adds once to the team's count.
                test(emptyStructure, "onememberseventaddsoncetotheteam", player -> {
                    ServerPlayer member = TestPlayers.join(player.server);
                    CriterionTestTask task = start(List.of(player, member), "team", ANY_FOOD, 5);
                    eat(member, Items.BREAD.getDefaultInstance());
                    assertProgress(player, task, 1);
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(member, task, 2);
                    TestPlayers.leave(member);
                    return player;
                }),
                test(emptyStructure, "fakeplayercountsonlyforautomationtasks", player -> {
                    CriterionTestTask manual = start(player, "fake_manual", ANY_FOOD, 5);
                    CriterionTestTask automated = start(player, "fake_automated", """
                            {"trigger": "minecraft:consume_item", "automation": true}
                            """, 5);
                    ServerPlayer fake =
                            fakePlayers.apply(player.serverLevel(), new GameProfile(player.getUUID(), "[Machine]"));
                    eat(fake, Items.BREAD.getDefaultInstance());
                    assertProgress(player, manual, 0);
                    assertProgress(player, automated, automatedCount);
                    // The fake player mustn't take over the owner's listeners, also for a task started after it exists.
                    CriterionTestTask later = start(player, "fake_later", ANY_FOOD, 5);
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(player, manual, 1);
                    assertProgress(player, later, 1);
                    return player;
                }),
                // A reward or other listener can fire a trigger while an outer trigger runs its listeners. The outer
                // call's player must hold again once the inner one returns.
                test(emptyStructure, "nestedtriggerrestorestheouterplayer", player -> {
                    ServerPlayer fake =
                            fakePlayers.apply(player.serverLevel(), new GameProfile(player.getUUID(), "[Machine]"));
                    ServerPlayer before = CriterionTaskTracker.INSTANCE.triggering(fake);
                    eat(player, Items.BREAD.getDefaultInstance());
                    ServerPlayer after = CriterionTaskTracker.INSTANCE.triggering(before);
                    if (!fake.equals(after)) {
                        throw new GameTestAssertException(
                                "Expected the fake player to be triggering again, but was " + after);
                    }
                    return player;
                }),
                test(emptyStructure, "spectatordoesnotcount", player -> {
                    CriterionTestTask task = start(player, "spectator", ANY_FOOD, 5);
                    player.setGameMode(GameType.SPECTATOR);
                    eat(player, Items.BREAD.getDefaultInstance());
                    player.setGameMode(GameType.SURVIVAL);
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(player, task, 1);
                    return player;
                }),
                test(emptyStructure, "taskcountsonceacrossdeathandrespawn", player -> {
                    CriterionTestTask task = start(player, "respawn", ANY_FOOD, 5);
                    eat(player, Items.BREAD.getDefaultInstance());
                    player.kill();
                    if (!player.isDeadOrDying()) {
                        throw new GameTestAssertException("Expected the player to be dead");
                    }
                    ServerPlayer respawned =
                            player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
                    eat(respawned, Items.BREAD.getDefaultInstance());
                    assertProgress(respawned, task, 2);
                    return respawned;
                }),
                test(emptyStructure, "taskcountsonceacrossdimensionchange", player -> {
                    CriterionTestTask task = start(player, "dimension", ANY_FOOD, 5);
                    eat(player, Items.BREAD.getDefaultInstance());
                    ServerLevel nether = player.server.getLevel(Level.NETHER);
                    player.changeDimension(new DimensionTransition(
                            nether, player.position(), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
                    if (!player.level().dimension().equals(Level.NETHER)) {
                        throw new GameTestAssertException("Expected the player to be in the Nether");
                    }
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(player, task, 2);
                    return player;
                }),
                test(emptyStructure, "taskcountsonceacrossleaveandrejoin", player -> {
                    CriterionTestTask task = start(player, "rejoin", ANY_FOOD, 5);
                    eat(player, Items.BREAD.getDefaultInstance());
                    TestPlayers.leave(player);
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(player, task, 1);
                    ServerPlayer rejoined = TestPlayers.join(player.server, player.getGameProfile());
                    eat(rejoined, Items.BREAD.getDefaultInstance());
                    assertProgress(rejoined, task, 2);
                    return rejoined;
                }),
                test(emptyStructure, "taskandadvancementcompletefromoneevent", player -> {
                    CriterionTestTask task = start(player, "coexist", ANY_FOOD, 1);
                    ResourceLocation id = ResourceLocation.withDefaultNamespace("husbandry/root");
                    AdvancementHolder advancement =
                            player.server.getAdvancements().get(id);
                    if (advancement == null) {
                        throw new GameTestAssertException("Missing advancement " + id);
                    }
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(player, task, 1);
                    if (!player.getAdvancements()
                            .getOrStartProgress(advancement)
                            .isDone()) {
                        throw new GameTestAssertException("Expected " + id + " to be done");
                    }
                    String saved = savedAdvancements(player);
                    if (!saved.contains(id.toString()) || saved.contains(CustomQuesting.MOD_ID)) {
                        throw new GameTestAssertException(
                                "Expected the saved advancements to hold " + id + " and no task, but were " + saved);
                    }
                    return player;
                }),
                new TestFunction(
                        RELOAD_BATCH,
                        "criteriontasks.taskcountsonceacrossreload",
                        emptyStructure,
                        400,
                        0L,
                        true,
                        CriterionTaskGameTests::countOnceAcrossReload));
    }

    // The body returns the player who is online at its end, which is a new ServerPlayer after a respawn or rejoin.
    private static TestFunction test(String structure, String name, UnaryOperator<ServerPlayer> body) {
        return new TestFunction(BATCH, "criteriontasks." + name, structure, 100, 0L, true, helper -> {
            TestPlayers.leave(body.apply(TestPlayers.join(helper.getLevel().getServer())));
            helper.succeed();
        });
    }

    // Runs what /reload runs, without the pack discovery that ReloadCommand adds.
    private static void countOnceAcrossReload(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer player = TestPlayers.join(server);
        CriterionTestTask task = start(player, "reload", ANY_FOOD, 5);
        eat(player, Items.BREAD.getDefaultInstance());
        TestReloads.waitFor(
                server, server.reloadResources(server.getPackRepository().getSelectedIds()));
        eat(player, Items.BREAD.getDefaultInstance());
        assertProgress(player, task, 2);
        TestPlayers.leave(player);
        helper.succeed();
    }

    private static void eat(ServerPlayer player, ItemStack food) {
        CriteriaTriggers.CONSUME_ITEM.trigger(player, food);
    }

    private static String savedAdvancements(ServerPlayer player) {
        player.getAdvancements().save();
        try {
            return Files.readString(player.server
                    .getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR)
                    .resolve(player.getUUID() + ".json"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
