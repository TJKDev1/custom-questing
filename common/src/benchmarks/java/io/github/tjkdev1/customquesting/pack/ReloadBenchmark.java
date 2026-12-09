package io.github.tjkdev1.customquesting.pack;

import io.github.tjkdev1.customquesting.quest.ScaleFixture;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.apache.logging.log4j.core.config.Configurator;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

// A quest-only reload of the scale fixture after one quest file changed: listing the folder, decoding that file and
// linking the whole book again. Its allocations change with the book, so the PR allocation check leaves it out.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Fork(1)
@Warmup(iterations = 5, time = 2)
@Measurement(iterations = 5, time = 2)
@State(Scope.Benchmark)
public class ReloadBenchmark {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private QuestLoader loader = new QuestLoader(Path.of("config"), ScaleFixture.TASK_TYPES, ScaleFixture.REWARD_TYPES);
    private Path quest = Path.of("");
    private String original = "";
    private boolean edited;

    @Setup
    public void setUp() throws IOException {
        // Every reload logs a summary line, thousands of them per run.
        Configurator.setLevel(QuestLoader.class.getName(), org.apache.logging.log4j.Level.WARN);
        loader = ScalePack.load(ScalePack.copyFixture());
        quest = loader.folder()
                .resolve("data/" + ScaleFixture.NAMESPACE + "/customquesting/quest/chapter_000/quest_000.json");
        original = Files.readString(quest, StandardCharsets.UTF_8);
        changeQuest();
        Set<ResourceLocation> changed = loader.reloadChanged();
        if (!changed.equals(Set.of(ResourceLocation.fromNamespaceAndPath(ScaleFixture.NAMESPACE, "chapter_000")))) {
            throw new IllegalStateException("A reload after changing one quest changed the chapters " + changed);
        }
    }

    // The title alternates between two lengths, so the file differs from the last load in content and size.
    @Setup(Level.Invocation)
    public void changeQuest() throws IOException {
        edited = !edited;
        Files.writeString(
                quest,
                edited ? original.replace("\"title\": \"", "\"title\": \"Edited ") : original,
                StandardCharsets.UTF_8);
    }

    @Benchmark
    public Set<ResourceLocation> reloadChanged() {
        return loader.reloadChanged();
    }
}
