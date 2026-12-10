package io.github.tjkdev1.customquesting.task;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.Covers;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.SubmissionTask;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.resource.ResourceType;
import io.github.tjkdev1.customquesting.resource.Store;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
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

// What the inventory and level mixins add to each change to a player's inventory or levels, and the check at the end
// of the tick. One player has a submission task without consume on the frontier, so a change marks them for the end of
// the tick; the other has none. The first player's quest has three tasks: one whose stand-in store holds less than it
// needs, one whose stand-in store holds all of it, which is done after the first check, and an xp task the player's
// levels never reach. So every check counts each store, and the quest never completes.
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@State(Scope.Benchmark)
public class SubmissionBenchmark {
    // ResourceType's constants load ItemFilter, whose codec needs the item registry.
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final UUID HOLDER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();
    private static final ResourceLocation EMPTY = ResourceLocation.fromNamespaceAndPath("benchmark", "empty");
    private static final ResourceLocation FULL = ResourceLocation.fromNamespaceAndPath("benchmark", "full");

    private ServerPlayer player = allocatePlayer();

    @Setup
    public void setUp() {
        TypeRegistry<TaskType<?>> types = new TypeRegistry<>();
        types.register(new TaskType<>(
                ResourceLocation.fromNamespaceAndPath("benchmark", "hold"),
                SubmissionTask.codec(
                        MapCodec.unit(Unit.INSTANCE),
                        Fields.required("amount", Fields.POSITIVE_INT),
                        Fields.required("from", ResourceLocation.CODEC.listOf())),
                new TaskShape.Submission<>(new ResourceType<>(
                        MapCodec.unit(Unit.INSTANCE), Map.of(EMPTY, new StandInStore(0), FULL, new StandInStore(1)))),
                false,
                List.of()));
        types.register(XpTask.TYPE);
        Codec<Quest> codec = Quest.codec(types, new TypeRegistry<>(), false);
        QuestIndex index = new QuestIndex(
                Map.of(
                        ResourceLocation.fromNamespaceAndPath("benchmark", "main"),
                        decode(Book.CODEC, "{\"format\": 1}")),
                Map.of(
                        ResourceLocation.fromNamespaceAndPath("benchmark", "start"),
                        decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Start\"}")),
                Map.of(
                        ResourceLocation.fromNamespaceAndPath("benchmark", "start/q"),
                        decode(
                                codec,
                                "{\"title\": \"q\", \"tasks\": [{\"id\": \"empty\", \"type\": \"benchmark:hold\","
                                        + " \"amount\": 1, \"from\": [\"benchmark:empty\"]}, {\"id\": \"full\", \"type\":"
                                        + " \"benchmark:hold\", \"amount\": 1, \"from\": [\"benchmark:full\"]}, {\"id\":"
                                        + " \"levels\", \"type\": \"customquesting:xp\", \"levels\": 1}]}")),
                List.of());
        QuestStates.of(new ProgressStore(), index).loggedIn(HOLDER, HOLDER);
    }

    // A ServerPlayer can't be built without a server, so the benchmark uses an instance whose constructor never ran.
    // The stand-in stores never read it, and its level, which the xp task's store reads, is 0. Reflection keeps javac's
    // warning for sun.misc.Unsafe out of the build.
    private static ServerPlayer allocatePlayer() {
        try {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe");
            Field field = unsafe.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            Object instance = field.get(null);
            return ServerPlayer.class.cast(
                    unsafe.getMethod("allocateInstance", Class.class).invoke(instance, ServerPlayer.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    // The player is already marked, as after the first slot that changes in a tick.
    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.task.Submissions#changed",
        "io.github.tjkdev1.customquesting.task.Submissions#mark",
        "io.github.tjkdev1.customquesting.task.EventSource#isStarted"
    })
    public void changedWithATask() {
        Submissions.changed(HOLDER);
    }

    // A tick in which the player's inventory changed: the player is marked, then drained at the end of the tick.
    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.task.Submissions#mark",
        "io.github.tjkdev1.customquesting.task.Submissions#drain"
    })
    public int changedThenDrained() {
        Submissions.changed(HOLDER);
        return Submissions.drain().size();
    }

    // One marked player's check of the three tasks.
    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.task.Submissions#tick",
        "io.github.tjkdev1.customquesting.task.EventSource#fire",
        "io.github.tjkdev1.customquesting.task.HeldListener#fire",
        "io.github.tjkdev1.customquesting.task.TaskShape.Submission#count",
        "io.github.tjkdev1.customquesting.task.TaskShape.Submission#submit",
        "io.github.tjkdev1.customquesting.progress.QuestStates#count",
        "io.github.tjkdev1.customquesting.progress.QuestStates#remaining",
        "io.github.tjkdev1.customquesting.resource.LevelStore#count"
    })
    public void tickWithThreeTasks() {
        Submissions.tick(HOLDER, player);
    }

    @Benchmark
    @Covers("io.github.tjkdev1.customquesting.task.Submissions#drain")
    public int idleDrain() {
        return Submissions.drain().size();
    }

    @Benchmark
    @Covers({
        "io.github.tjkdev1.customquesting.task.Submissions#changed",
        "io.github.tjkdev1.customquesting.task.EventSource#isStarted"
    })
    public void changedWithoutATask() {
        Submissions.changed(OTHER);
    }

    private record StandInStore(long held) implements Store<Unit> {
        @Override
        public long count(ServerPlayer player, Unit filter) {
            return held;
        }

        @Override
        public long extract(ServerPlayer player, Unit filter, long amount, boolean simulate) {
            return Math.min(held, amount);
        }
    }
}
