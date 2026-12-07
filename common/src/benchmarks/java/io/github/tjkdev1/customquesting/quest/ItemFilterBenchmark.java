package io.github.tjkdev1.customquesting.quest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

// ItemFilter.test runs per event for every item task on a team's frontier, so the GC profiler must show no
// allocations for any field.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@State(Scope.Benchmark)
public class ItemFilterBenchmark {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final ItemFilter byId = parse("{\"id\":\"minecraft:iron_sword\"}");
    private final ItemFilter byComponents =
            parse("{\"id\":\"minecraft:iron_sword\",\"components\":{\"minecraft:damage\":5}}");
    private final ItemFilter byPredicate = parse("{\"predicate\":{\"count\":{\"min\":1}}}");
    private final ItemStack stack = damagedSword();

    @Benchmark
    public boolean id() {
        return byId.test(stack);
    }

    @Benchmark
    public boolean components() {
        return byComponents.test(stack);
    }

    @Benchmark
    public boolean predicate() {
        return byPredicate.test(stack);
    }

    private static ItemFilter parse(String json) {
        return ItemFilter.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .getOrThrow();
    }

    private static ItemStack damagedSword() {
        ItemStack stack = new ItemStack(Items.IRON_SWORD);
        stack.set(DataComponents.DAMAGE, 5);
        return stack;
    }
}
