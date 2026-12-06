package io.github.tjkdev1.customquesting.gametest;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.task.CriterionTask;
import io.github.tjkdev1.customquesting.task.CriterionTaskTracker;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.critereon.ConsumeItemTrigger;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;

// Each loader registers these through a @GameTestGenerator method and passes the id of its own empty structure.
public final class CriterionTaskGameTests {
    private static final String BATCH = "customquesting";
    // A reload reloads every online player's advancements, so that test runs in a batch of its own.
    private static final String RELOAD_BATCH = "customquesting_reload";
    private static final Criterion<ConsumeItemTrigger.TriggerInstance> ANY_FOOD =
            ConsumeItemTrigger.TriggerInstance.usedItem();

    private CriterionTaskGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(
                test(emptyStructure, "taskcountsmatchingtriggersuntilcomplete", player -> {
                    CriterionTask task =
                            start(player, "eat_bread", ConsumeItemTrigger.TriggerInstance.usedItem(Items.BREAD), 2);
                    eat(player, Items.APPLE.getDefaultInstance());
                    assertProgress(player, task, 0);
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(player, task, 1);
                    eat(player, Items.BREAD.getDefaultInstance());
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(player, task, 2);
                    return player;
                }),
                test(emptyStructure, "taskcountsonceacrossdeathandrespawn", player -> {
                    CriterionTask task = start(player, "respawn", ANY_FOOD, 5);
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
                    CriterionTask task = start(player, "dimension", ANY_FOOD, 5);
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
                    CriterionTask task = start(player, "rejoin", ANY_FOOD, 5);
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
                    CriterionTask task = start(player, "coexist", ANY_FOOD, 1);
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
        CriterionTask task = start(player, "reload", ANY_FOOD, 5);
        eat(player, Items.BREAD.getDefaultInstance());
        CompletableFuture<Void> reload =
                server.reloadResources(server.getPackRepository().getSelectedIds());
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (!reload.isDone()) {
                        throw new GameTestAssertException("Waiting for the reload");
                    }
                })
                .thenExecute(() -> {
                    reload.join();
                    eat(player, Items.BREAD.getDefaultInstance());
                    assertProgress(player, task, 2);
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }

    private static CriterionTask start(ServerPlayer player, String name, Criterion<?> criterion, int count) {
        CriterionTask task = new CriterionTask(
                ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "task/gametest/" + name),
                criterion,
                count);
        CriterionTaskTracker.INSTANCE.start(player.getAdvancements(), player.getUUID(), task);
        return task;
    }

    private static void eat(ServerPlayer player, ItemStack food) {
        CriteriaTriggers.CONSUME_ITEM.trigger(player, food);
    }

    private static void assertProgress(ServerPlayer player, CriterionTask task, int expected) {
        int actual = CriterionTaskTracker.INSTANCE.progress(player.getUUID(), task.id());
        if (actual != expected) {
            throw new GameTestAssertException(
                    "Expected progress " + expected + " on " + task.id() + ", but was " + actual);
        }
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
