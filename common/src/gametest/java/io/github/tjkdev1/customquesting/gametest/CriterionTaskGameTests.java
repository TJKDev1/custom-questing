package io.github.tjkdev1.customquesting.gametest;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.task.CriterionTask;
import io.github.tjkdev1.customquesting.task.CriterionTaskTracker;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.critereon.ConsumeItemTrigger;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// Each loader registers these through a @GameTestGenerator method and passes the id of its own empty structure.
public final class CriterionTaskGameTests {
    private static final String BATCH = "customquesting";

    private CriterionTaskGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(test(emptyStructure, "taskcountsmatchingtriggersuntilcomplete", player -> {
            CriterionTask task = task("eat_bread", ConsumeItemTrigger.TriggerInstance.usedItem(Items.BREAD), 2);
            CriterionTaskTracker.INSTANCE.start(player.getAdvancements(), player.getUUID(), task);

            eat(player, new ItemStack(Items.APPLE));
            assertProgress(player, task, 0);
            eat(player, new ItemStack(Items.BREAD));
            assertProgress(player, task, 1);
            eat(player, new ItemStack(Items.BREAD));
            eat(player, new ItemStack(Items.BREAD));
            assertProgress(player, task, 2);
        }));
    }

    private static TestFunction test(String structure, String name, Consumer<ServerPlayer> body) {
        return new TestFunction(BATCH, "criteriontasks." + name, structure, 100, 0L, true, helper -> {
            ServerPlayer player = TestPlayers.join(helper.getLevel().getServer());
            try {
                body.accept(player);
            } finally {
                TestPlayers.leave(player);
            }
            helper.succeed();
        });
    }

    private static CriterionTask task(String name, Criterion<?> criterion, int count) {
        return new CriterionTask(
                ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "task/gametest/" + name),
                criterion,
                count);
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
}
