package io.github.tjkdev1.customquesting.progress;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.Covers;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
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

// The cost of queuing quest events for a player who has the book open, of a tick with nothing to send, and of a
// client asking again for the chapter it has open.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@State(Scope.Benchmark)
public class ProgressSyncBenchmark {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final ResourceLocation BOOK = ResourceLocation.fromNamespaceAndPath("examplepack", "main");
    private static final ResourceLocation CHAPTER = ResourceLocation.fromNamespaceAndPath("examplepack", "start");
    private static final ResourceLocation QUEST = ResourceLocation.fromNamespaceAndPath("examplepack", "start/wood");
    private static final RewardKey REWARD = new RewardKey(QUEST, "planks");

    private static final QuestIndex INDEX = index();

    private final UUID player = UUID.randomUUID();
    private final ProgressSync sync = new ProgressSync(new ProgressStore(), () -> INDEX, (to, update) -> {});

    private static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static QuestIndex index() {
        Codec<Quest> questCodec = Quest.codec(new TypeRegistry<>(), new TypeRegistry<>(), false);
        return new QuestIndex(
                Map.of(BOOK, decode(Book.CODEC, "{\"format\": 1}")),
                Map.of(CHAPTER, decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Start\"}")),
                Map.of(QUEST, decode(questCodec, "{\"title\": \"Wood\"}")),
                List.of());
    }

    @Setup
    public void setUp() {
        sync.open(player, CHAPTER);
        sync.flush(0);
    }

    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.progress.ProgressSync#taskProgressed",
        "io.github.tjkdev1.customquesting.progress.ProgressSync#changed",
        "io.github.tjkdev1.customquesting.progress.ProgressSync#indexOf"
    })
    public void taskProgressed() {
        sync.taskProgressed(player, player, QUEST, "logs", 1);
    }

    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.progress.ProgressSync#completed",
        "io.github.tjkdev1.customquesting.progress.ProgressSync#changed",
        "io.github.tjkdev1.customquesting.progress.ProgressSync#indexOf"
    })
    public void completed() {
        sync.completed(player, player, QUEST);
    }

    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.progress.ProgressSync#claimed",
        "io.github.tjkdev1.customquesting.progress.ProgressSync#indexOf"
    })
    public void claimed() {
        sync.claimed(player, REWARD);
    }

    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.progress.ProgressSync#flush")
    public void idleTick() {
        sync.flush(1);
    }

    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.progress.ProgressSync#open")
    public void reopen() {
        sync.open(player, CHAPTER);
    }
}
