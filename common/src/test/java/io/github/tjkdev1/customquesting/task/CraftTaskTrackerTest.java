package io.github.tjkdev1.customquesting.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CraftTaskTrackerTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final CraftTaskTracker tracker = new CraftTaskTracker();
    private final UUID player = UUID.randomUUID();

    @Test
    void taskCountsTheCraftedAmountUpToItsCount() {
        CraftTask task = planks("planks", 10);
        tracker.start(player, task);

        tracker.craft(player, new ItemStack(Items.OAK_PLANKS, 4), 4);
        assertEquals(4, tracker.progress(player, task.id()));

        tracker.craft(player, new ItemStack(Items.OAK_PLANKS, 8), 8);
        assertEquals(10, tracker.progress(player, task.id()));
    }

    @Test
    void completedTaskStopsCountingEvenWhenStartedAgain() {
        CraftTask task = planks("planks", 4);
        tracker.start(player, task);
        tracker.craft(player, new ItemStack(Items.OAK_PLANKS, 4), 4);

        tracker.start(player, task);
        tracker.craft(player, new ItemStack(Items.OAK_PLANKS, 4), 4);

        assertEquals(4, tracker.progress(player, task.id()));
    }

    @Test
    void taskStartedTwiceCountsEachCraftOnce() {
        CraftTask task = planks("planks", 10);
        tracker.start(player, task);
        tracker.start(player, task);

        tracker.craft(player, new ItemStack(Items.OAK_PLANKS, 4), 4);

        assertEquals(4, tracker.progress(player, task.id()));
    }

    @Test
    void craftCountsEveryMatchingTaskAndSkipsTheRest() {
        CraftTask first = planks("first", 1);
        CraftTask second = planks("second", 8);
        CraftTask sticks = new CraftTask(
                id("sticks"), ItemPredicate.Builder.item().of(Items.STICK).build(), 8);
        tracker.start(player, first);
        tracker.start(player, second);
        tracker.start(player, sticks);

        tracker.craft(player, new ItemStack(Items.OAK_PLANKS, 4), 4);

        assertEquals(1, tracker.progress(player, first.id()));
        assertEquals(4, tracker.progress(player, second.id()));
        assertEquals(0, tracker.progress(player, sticks.id()));
    }

    @Test
    void craftIgnoresPlayersWithoutTasks() {
        CraftTask task = planks("planks", 4);
        tracker.start(player, task);
        UUID other = UUID.randomUUID();

        tracker.craft(other, new ItemStack(Items.OAK_PLANKS, 4), 4);

        assertEquals(0, tracker.progress(other, task.id()));
        assertEquals(0, tracker.progress(player, task.id()));
    }

    private static CraftTask planks(String name, int count) {
        return new CraftTask(
                id(name), ItemPredicate.Builder.item().of(Items.OAK_PLANKS).build(), count);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("customquesting", "task/test/" + name);
    }
}
