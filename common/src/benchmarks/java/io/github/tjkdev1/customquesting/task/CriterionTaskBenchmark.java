package io.github.tjkdev1.customquesting.task;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.Covers;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementRequirements;
import net.minecraft.advancements.AdvancementRewards;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;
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

// The cost of criterion task listeners per event, without a server. A player's team has one quest per listener, each
// with a criterion task on inventory_changed waiting for a different item, and the player picks up an item that one of
// them waits for.
// dispatch repeats the listener loop of SimpleCriterionTrigger.trigger, minus the LootContext it builds once per
// event, and passes the match to CriterionTaskTracker.award as PlayerAdvancementsMixin does. See
// docs/COMPAT.md#proving-it.
// fakePlayerEvent is what SimpleCriterionTriggerMixin adds to an inventory_changed event from a NeoForge fake player
// with the player's UUID, whose advancements are another object, when one task matches.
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

    private final CriterionTaskTracker tracker = CriterionTaskTracker.INSTANCE;
    private final UUID player = UUID.randomUUID();
    private final Set<CriterionTrigger.Listener<InventoryChangeTrigger.TriggerInstance>> listenerSet = new HashSet<>();
    // Without a server, PlayerAdvancements only needs an empty advancement manager and a file that doesn't exist.
    private final PlayerAdvancements advancements = new PlayerAdvancements(
            null, null, new ServerAdvancementManager(null), Path.of("missing-advancements.json"), null);
    // A single-item condition never reads the inventory, so it needs no player.
    private final Inventory inventory = new Inventory(null);
    private final Predicate<SimpleCriterionTrigger.SimpleInstance> oneTask = this::firstTested;
    private int tested;
    private final PlayerAdvancements fakeAdvancements = new PlayerAdvancements(
            null, null, new ServerAdvancementManager(null), Path.of("missing-advancements.json"), null);
    private final AdvancementHolder vanillaHolder =
            new AdvancementHolder(ResourceLocation.withDefaultNamespace("story/root"), ADVANCEMENT);
    private ItemStack pickedUp = ItemStack.EMPTY;
    private AdvancementHolder taskHolder = vanillaHolder;

    // One quest per listener, each with a criterion task whose count is out of reach, so no quest completes.
    @Setup
    public void setUp() {
        List<Item> items = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (!item.getDefaultInstance().isEmpty() && items.size() < listeners) {
                items.add(item);
            }
        }
        TypeRegistry<TaskType<?>> types = new TypeRegistry<>();
        types.register(CriterionTask.TYPE);
        Codec<Quest> codec = Quest.codec(types, new TypeRegistry<>(), false);
        DynamicOps<JsonElement> ops = RegistryOps.create(
                JsonOps.INSTANCE, HolderLookup.Provider.create(Stream.of(BuiltInRegistries.ITEM.asLookup())));
        Map<ResourceLocation, Quest> quests = new HashMap<>();
        for (int i = 0; i < listeners; i++) {
            ResourceLocation quest = ResourceLocation.fromNamespaceAndPath("benchmark", "start/q" + i);
            Item item = items.get(i);
            quests.put(
                    quest,
                    decode(
                            codec,
                            ops,
                            "{\"title\": \"q" + i + "\", \"tasks\": [{\"id\": \"task\", \"type\":"
                                    + " \"customquesting:criterion\", \"trigger\": \"minecraft:inventory_changed\","
                                    + " \"automation\": true, \"conditions\": {\"items\": [{\"items\": \""
                                    + BuiltInRegistries.ITEM.getKey(item)
                                    + "\"}]}, \"count\": " + Integer.MAX_VALUE + "}]}"));
            AdvancementHolder holder = new AdvancementHolder(CriterionTaskTracker.holderId(quest, "task"), ADVANCEMENT);
            listenerSet.add(new CriterionTrigger.Listener<>(
                    InventoryChangeTrigger.TriggerInstance.hasItems(item).triggerInstance(), holder, "task"));
            taskHolder = holder;
        }
        QuestIndex index = new QuestIndex(
                Map.of(
                        ResourceLocation.fromNamespaceAndPath("benchmark", "main"),
                        decode(Book.CODEC, JsonOps.INSTANCE, "{\"format\": 1}")),
                Map.of(
                        ResourceLocation.fromNamespaceAndPath("benchmark", "start"),
                        decode(Chapter.CODEC, JsonOps.INSTANCE, "{\"format\": 1, \"title\": \"Start\"}")),
                quests,
                List.of());
        tracker.registerListeners(advancements, player);
        QuestStates.of(new ProgressStore(), index).loggedIn(player, player);
        pickedUp = new ItemStack(items.get(listeners - 1));
    }

    private static <A> A decode(Codec<A> codec, DynamicOps<JsonElement> ops, String json) {
        return codec.parse(ops, JsonParser.parseString(json)).getOrThrow();
    }

    // What the mixin adds to an award call for a task's listener.
    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.task.CriterionTaskTracker#award")
    public boolean awardTask() {
        return tracker.award(advancements, null, player, taskHolder);
    }

    // What the mixin adds to every award call for a vanilla advancement.
    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.task.CriterionTaskTracker#award")
    public boolean awardVanillaAdvancement() {
        return tracker.award(advancements, null, player, vanillaHolder);
    }

    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.task.CriterionTaskTracker#award")
    public int dispatch() {
        int awarded = 0;
        for (CriterionTrigger.Listener<InventoryChangeTrigger.TriggerInstance> listener : listenerSet) {
            InventoryChangeTrigger.TriggerInstance conditions = listener.trigger();
            if (conditions.matches(inventory, pickedUp, 0, 35, 1)
                    && conditions.player().isEmpty()
                    && tracker.award(advancements, null, player, listener.advancement())) {
                awarded++;
            }
        }
        return awarded;
    }

    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.task.CriterionTaskTracker#triggering",
        "io.github.tjkdev1.customquesting.task.CriterionTaskTracker#triggerFake"
    })
    public void fakePlayerEvent() {
        tested = 0;
        ServerPlayer previous = tracker.triggering(null);
        tracker.triggerFake(CriteriaTriggers.INVENTORY_CHANGED, player, fakeAdvancements, null, oneTask);
        tracker.triggering(previous);
    }

    // Matches the first task tested in each event. Vanilla's own tests of the conditions allocate on some forks; see
    // jmhAllocations in common/build.gradle.kts.
    private boolean firstTested(SimpleCriterionTrigger.SimpleInstance instance) {
        return tested++ == 0;
    }
}
