package io.github.tjkdev1.customquesting.task;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

// What the ItemStack.onCraftedBy mixin adds to each craft, without a server. The player has incomplete craft tasks,
// each waiting for a different item, and crafts the item the last one waits for. With no tasks, craft returns after one
// map lookup.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@State(Scope.Benchmark)
public class CraftTaskBenchmark {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Param({"0", "10", "100"})
    public int tasks;

    private final CraftTaskTracker tracker = new CraftTaskTracker();
    private final UUID player = UUID.randomUUID();
    private ItemStack crafted = new ItemStack(Items.STONE);

    @Setup
    public void setUp() {
        List<Item> items = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (!item.getDefaultInstance().isEmpty() && items.size() < tasks) {
                items.add(item);
            }
        }
        // The count never fills within a run, so every task stays incomplete.
        for (int i = 0; i < tasks; i++) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("customquesting", "task/benchmark/" + i);
            ItemPredicate result = ItemPredicate.Builder.item().of(items.get(i)).build();
            tracker.start(player, new CraftTask(id, result, Integer.MAX_VALUE));
            crafted = new ItemStack(items.get(i));
        }
    }

    @Benchmark
    public void craft() {
        tracker.craft(player, crafted, 1);
    }
}
