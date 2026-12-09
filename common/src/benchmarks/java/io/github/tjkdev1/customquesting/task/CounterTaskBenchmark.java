package io.github.tjkdev1.customquesting.task;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.Covers;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.CounterTask;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.resources.ResourceLocation;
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

// The cost of one event for a player whose team's frontier has a counter task per quest, each waiting for a
// different block. The event matches the last task; its count is out of reach, so the quest never completes.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@State(Scope.Benchmark)
public class CounterTaskBenchmark {
    private static final UUID PLAYER = UUID.randomUUID();

    // At 1,000 tasks an event takes long enough that JMH's own allocations, spread over fewer events, pass the
    // allocation check's tolerance.
    @Param({"10", "100"})
    public int tasks;

    private final EventSource<ResourceLocation> counted = new EventSource<>(block -> block);
    private final EventSource<ResourceLocation> distinct = new EventSource<>(block -> block);
    private ResourceLocation block = ResourceLocation.withDefaultNamespace("block");

    @Setup
    public void setUp() {
        TypeRegistry<TaskType<?>> types = new TypeRegistry<>();
        types.register(type("counted", counted));
        types.register(type("distinct", distinct));
        Codec<Quest> codec = Quest.codec(types, new TypeRegistry<>(), false);
        Map<ResourceLocation, Quest> quests = new HashMap<>();
        for (int i = 0; i < tasks; i++) {
            block = ResourceLocation.withDefaultNamespace("block_" + i);
            String fields = ", \"block\": \"" + block + "\", \"count\": " + Integer.MAX_VALUE;
            quests.put(
                    ResourceLocation.fromNamespaceAndPath("benchmark", "start/q" + i),
                    decode(
                            codec,
                            "{\"title\": \"q" + i + "\", \"tasks\": [{\"id\": \"counted\", \"type\":"
                                    + " \"benchmark:counted\"" + fields + "}, {\"id\": \"distinct\", \"type\":"
                                    + " \"benchmark:distinct\", \"distinct\": true" + fields + "}]}"));
        }
        QuestIndex index = new QuestIndex(
                Map.of(
                        ResourceLocation.fromNamespaceAndPath("benchmark", "main"),
                        decode(Book.CODEC, "{\"format\": 1}")),
                Map.of(
                        ResourceLocation.fromNamespaceAndPath("benchmark", "start"),
                        decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Start\"}")),
                quests,
                List.of());
        ProgressStore store = new ProgressStore();
        QuestStates.of(store, index).loggedIn(PLAYER, PLAYER);
    }

    private static TaskType<CounterTask<ResourceLocation>> type(String name, EventSource<ResourceLocation> source) {
        return new TaskType<>(
                ResourceLocation.fromNamespaceAndPath("benchmark", name),
                CounterTask.codec(Fields.required("block", ResourceLocation.CODEC)),
                new TaskShape.Counter<>(source, ResourceLocation::equals),
                false,
                List.of());
    }

    private static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.task.EventSource#fire",
        "io.github.tjkdev1.customquesting.task.CounterListener#fire",
        "io.github.tjkdev1.customquesting.task.CounterListener#isActive",
        "io.github.tjkdev1.customquesting.progress.QuestStates.Frontier#isListening",
        "io.github.tjkdev1.customquesting.progress.QuestStates#incomplete",
        "io.github.tjkdev1.customquesting.progress.QuestStates#progressed",
        "io.github.tjkdev1.customquesting.progress.QuestStates#completeIfDone",
        "io.github.tjkdev1.customquesting.progress.QuestStates#tasksDone",
        "io.github.tjkdev1.customquesting.progress.QuestStates#target",
        "io.github.tjkdev1.customquesting.progress.QuestStates#shape",
        "io.github.tjkdev1.customquesting.progress.QuestStates#add"
    })
    public void count() {
        counted.fire(PLAYER, false, block);
    }

    // After the first event, each one finds its key already counted.
    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.task.EventSource#fire",
        "io.github.tjkdev1.customquesting.task.CounterListener#fire",
        "io.github.tjkdev1.customquesting.task.CounterListener#isActive",
        "io.github.tjkdev1.customquesting.progress.QuestStates.Frontier#isListening",
        "io.github.tjkdev1.customquesting.progress.QuestStates#incomplete",
        "io.github.tjkdev1.customquesting.progress.QuestStates#progressed",
        "io.github.tjkdev1.customquesting.progress.QuestStates#completeIfDone",
        "io.github.tjkdev1.customquesting.progress.QuestStates#tasksDone",
        "io.github.tjkdev1.customquesting.progress.QuestStates#target",
        "io.github.tjkdev1.customquesting.progress.QuestStates#shape",
        "io.github.tjkdev1.customquesting.progress.QuestStates#addDistinct"
    })
    public void countDistinct() {
        distinct.fire(PLAYER, false, block);
    }
}
