package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.Covers;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementRequirements;
import net.minecraft.advancements.AdvancementRewards;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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

// The cost of criterion task listeners per event, without a server. A player has one task per listener on
// inventory_changed, each waiting for a different item, and picks up an item that one of them waits for.
// dispatch repeats the listener loop of SimpleCriterionTrigger.trigger, minus the LootContext it builds once per
// event, and passes the match to CriterionTaskTracker.award as PlayerAdvancementsMixin does. See
// docs/COMPAT.md#proving-it.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@State(Scope.Benchmark)
public class CriterionTaskBenchmark {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final Advancement ADVANCEMENT = new Advancement(
            Optional.empty(),
            Optional.empty(),
            AdvancementRewards.EMPTY,
            Map.of(),
            AdvancementRequirements.EMPTY,
            false);

    @Param({"10", "100", "1000"})
    public int listeners;

    private final CriterionTaskTracker tracker = new CriterionTaskTracker();
    private final UUID player = UUID.randomUUID();
    private final Set<CriterionTrigger.Listener<InventoryChangeTrigger.TriggerInstance>> listenerSet = new HashSet<>();
    // Without a server, PlayerAdvancements only needs an empty advancement manager and a file that doesn't exist.
    private final PlayerAdvancements advancements = new PlayerAdvancements(
            null, null, new ServerAdvancementManager(null), Path.of("missing-advancements.json"), null);
    // A single-item condition never reads the inventory, so it needs no player.
    private final Inventory inventory = new Inventory(null);
    private final AdvancementHolder vanillaHolder =
            new AdvancementHolder(ResourceLocation.withDefaultNamespace("story/root"), ADVANCEMENT);
    private ItemStack pickedUp = ItemStack.EMPTY;
    private AdvancementHolder taskHolder = vanillaHolder;

    @Setup
    public void setUp() {
        List<Item> items = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (!item.getDefaultInstance().isEmpty() && items.size() < listeners) {
                items.add(item);
            }
        }
        for (int i = 0; i < listeners; i++) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("customquesting", "task/benchmark/" + i);
            Criterion<InventoryChangeTrigger.TriggerInstance> criterion =
                    InventoryChangeTrigger.TriggerInstance.hasItems(items.get(i));
            tracker.start(advancements, player, new CriterionTask(id, criterion, Integer.MAX_VALUE));
            AdvancementHolder holder = new AdvancementHolder(id, ADVANCEMENT);
            listenerSet.add(new CriterionTrigger.Listener<>(criterion.triggerInstance(), holder, "task"));
            taskHolder = holder;
        }
        pickedUp = new ItemStack(items.get(listeners - 1));
    }

    // What the mixin adds to an award call for a task's listener.
    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.task.CriterionTaskTracker#award")
    public boolean awardTask() {
        return tracker.award(advancements, player, taskHolder);
    }

    // What the mixin adds to every award call for a vanilla advancement.
    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.task.CriterionTaskTracker#award")
    public boolean awardVanillaAdvancement() {
        return tracker.award(advancements, player, vanillaHolder);
    }

    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.task.CriterionTaskTracker#award")
    public int dispatch() {
        int awarded = 0;
        for (CriterionTrigger.Listener<InventoryChangeTrigger.TriggerInstance> listener : listenerSet) {
            InventoryChangeTrigger.TriggerInstance conditions = listener.trigger();
            if (conditions.matches(inventory, pickedUp, 0, 35, 1)
                    && conditions.player().isEmpty()
                    && tracker.award(advancements, player, listener.advancement())) {
                awarded++;
            }
        }
        return awarded;
    }
}
