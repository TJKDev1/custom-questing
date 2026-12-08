package io.github.tjkdev1.customquesting.quest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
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

// Decoding and linking the scale fixture, the two steps of a load after the files are read. Decoding runs on one
// thread here; the loader spreads it over several. Its allocations change with the book, so the PR allocation check
// leaves this class out and the nightly benchmarks workflow reports them.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Fork(1)
@Warmup(iterations = 5, time = 2)
@Measurement(iterations = 5, time = 2)
@State(Scope.Benchmark)
public class ScaleBenchmark {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final Codec<Quest> questCodec = Quest.codec(ScaleFixture.TASK_TYPES, ScaleFixture.REWARD_TYPES, false);
    private final List<ResourceLocation> ids = new ArrayList<>();
    private final List<String> kinds = new ArrayList<>();
    private final List<String> texts = new ArrayList<>();
    private Decoded decoded = new Decoded(Map.of(), Map.of(), Map.of());

    @Setup
    public void setUp() {
        Path folder = Path.of(System.getProperty("customquesting.scaleFixture"))
                .resolve("data")
                .resolve(ScaleFixture.NAMESPACE)
                .resolve("customquesting");
        for (String kind : List.of("book", "chapter", "quest")) {
            Path kindFolder = folder.resolve(kind);
            try (Stream<Path> files = Files.walk(kindFolder)) {
                for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                    String path = kindFolder.relativize(file).toString().replace('\\', '/');
                    ids.add(ResourceLocation.fromNamespaceAndPath(
                            ScaleFixture.NAMESPACE, path.substring(0, path.length() - ".json".length())));
                    kinds.add(kind);
                    texts.add(Files.readString(file, StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        decoded = decode();
        if (decoded.quests.size() != ScaleFixture.QUESTS || decoded.chapters.size() != ScaleFixture.CHAPTERS) {
            throw new IllegalStateException("The scale fixture has " + decoded.quests.size() + " quests in "
                    + decoded.chapters.size() + " chapters; regenerate it with ./gradlew :common:scaleFixture");
        }
    }

    @Benchmark
    public Decoded decode() {
        Decoded result = new Decoded(new HashMap<>(), new HashMap<>(), new HashMap<>());
        for (int i = 0; i < texts.size(); i++) {
            JsonElement json = JsonParser.parseString(texts.get(i));
            ResourceLocation id = ids.get(i);
            switch (kinds.get(i)) {
                case "book" ->
                    result.books.put(
                            id, Book.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
                case "chapter" ->
                    result.chapters.put(
                            id, Chapter.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
                case "quest" ->
                    result.quests.put(
                            id, questCodec.parse(JsonOps.INSTANCE, json).getOrThrow());
                default -> throw new IllegalStateException("No codec for " + kinds.get(i));
            }
        }
        return result;
    }

    @Benchmark
    public QuestIndex link() {
        return new QuestIndex(decoded.books, decoded.chapters, decoded.quests, List.of());
    }

    public record Decoded(
            Map<ResourceLocation, Book> books,
            Map<ResourceLocation, Chapter> chapters,
            Map<ResourceLocation, Quest> quests) {}
}
