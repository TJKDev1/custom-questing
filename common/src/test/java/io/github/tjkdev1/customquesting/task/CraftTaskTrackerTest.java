package io.github.tjkdev1.customquesting.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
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

    @Test
    void craftMatchesResultsAsVanillasItemPredicateDoes() {
        DynamicOps<JsonElement> ops = RegistryOps.create(
                JsonOps.INSTANCE, HolderLookup.Provider.create(Stream.of(BuiltInRegistries.ITEM.asLookup())));
        ItemStack damagedSword = new ItemStack(Items.IRON_SWORD);
        damagedSword.set(DataComponents.DAMAGE, 5);
        List<ItemStack> stacks = List.of(
                new ItemStack(Items.OAK_PLANKS, 1),
                new ItemStack(Items.OAK_PLANKS, 2),
                damagedSword,
                new ItemStack(Items.IRON_SWORD));

        for (String json : List.of(
                "{\"items\":\"minecraft:oak_planks\"}",
                "{\"count\":{\"min\":2}}",
                "{\"components\":{\"minecraft:damage\":5}}",
                "{\"predicates\":{\"minecraft:damage\":{\"damage\":5}}}")) {
            ItemPredicate result =
                    ItemPredicate.CODEC.parse(ops, JsonParser.parseString(json)).getOrThrow();
            for (ItemStack stack : stacks) {
                CraftTaskTracker fresh = new CraftTaskTracker();
                CraftTask task = new CraftTask(id("predicate"), result, 1);
                fresh.start(player, task);

                fresh.craft(player, stack, 1);

                assertEquals(result.test(stack) ? 1 : 0, fresh.progress(player, task.id()), json + " on " + stack);
            }
        }
    }

    private static CraftTask planks(String name, int count) {
        return new CraftTask(
                id(name), ItemPredicate.Builder.item().of(Items.OAK_PLANKS).build(), count);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("customquesting", "task/test/" + name);
    }
}
