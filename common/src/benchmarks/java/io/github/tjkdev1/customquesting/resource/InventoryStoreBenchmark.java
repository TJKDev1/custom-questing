package io.github.tjkdev1.customquesting.resource;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.Covers;
import io.github.tjkdev1.customquesting.quest.ItemFilter;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

// What an item task without consume costs at the end of each tick in which the player's inventory changed: every slot
// of a full inventory, half of them stone the task counts and half dirt it doesn't.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@State(Scope.Benchmark)
public class InventoryStoreBenchmark {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final Inventory inventory = new Inventory(null);
    private final ItemFilter stone = ItemFilter.CODEC
            .parse(JsonOps.INSTANCE, JsonParser.parseString("{\"id\":\"minecraft:stone\"}"))
            .getOrThrow();

    @Setup
    public void setUp() {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            inventory.setItem(slot, new ItemStack(slot % 2 == 0 ? Items.STONE : Items.DIRT, 16));
        }
    }

    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.resource.InventoryStore#count")
    public long fullInventory() {
        return InventoryStore.count(inventory, stone);
    }
}
