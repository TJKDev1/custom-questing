package io.github.tjkdev1.customquesting.network;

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
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.jspecify.annotations.Nullable;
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

// The cost of a ChapterRequest the server doesn't answer: a chapter the player was already sent since their last
// manifest, as a client sending requests in a loop makes it, and a chapter the book doesn't have.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@State(Scope.Benchmark)
public class BookSyncBenchmark {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final ResourceLocation BOOK = ResourceLocation.fromNamespaceAndPath("examplepack", "main");
    private static final ResourceLocation START = ResourceLocation.fromNamespaceAndPath("examplepack", "start");
    private static final ResourceLocation REMOVED = ResourceLocation.fromNamespaceAndPath("examplepack", "removed");
    private static final RegistryOps<?> NO_REGISTRIES =
            HolderLookup.Provider.create(Stream.empty()).createSerializationContext(JsonOps.INSTANCE);
    private static final Codec<Quest> QUEST = Quest.codec(new TypeRegistry<>(), new TypeRegistry<>(), false);

    private final UUID player = UUID.randomUUID();
    private BookSync sync = BookSync.EMPTY;

    private static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Setup
    public void setUp() {
        Book book = decode(Book.CODEC, "{\"format\": 1}");
        Map<ResourceLocation, Chapter> chapters =
                Map.of(START, decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Start\"}"));
        QuestIndex index = new QuestIndex(Map.of(BOOK, book), chapters, Map.of(), List.of());
        sync = BookSync.build(
                book, index.chaptersOf(BOOK), chapters, index, QUEST, NO_REGISTRIES, BookSync.EMPTY, chapters.keySet());
        sync.manifestFor(player, false);
        sync.answer(player, START);
    }

    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.network.BookSync#answer")
    public @Nullable PublicChapter repeatedRequest() {
        return sync.answer(player, START);
    }

    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.network.BookSync#answer")
    public @Nullable PublicChapter unknownChapter() {
        return sync.answer(player, REMOVED);
    }
}
