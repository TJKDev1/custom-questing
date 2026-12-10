package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import io.github.tjkdev1.customquesting.reward.ChoiceReward;
import io.github.tjkdev1.customquesting.reward.RandomReward;
import io.github.tjkdev1.customquesting.task.TaskShape;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

// These tests register each type that has a schema fragment with a codec that keeps its fields as they were read.
// choice and random use their real types, so the nesting rules are checked. Each task and reward issue replaces its
// placeholder with the real type.
class FixtureDecodeTest {
    private static final Set<String> ENTRY_KEYS = Set.of("id", "type");
    private static final MapCodec<Dynamic<?>> FIELDS = new MapCodec<>() {
        @Override
        public <T> Stream<T> keys(DynamicOps<T> ops) {
            return Stream.empty();
        }

        @Override
        public <T> DataResult<Dynamic<?>> decode(DynamicOps<T> ops, MapLike<T> input) {
            return DataResult.success(new Dynamic<>(
                    ops,
                    ops.createMap(input.entries()
                            .filter(field -> !ENTRY_KEYS.contains(
                                    ops.getStringValue(field.getFirst()).getOrThrow())))));
        }

        @Override
        public <T> RecordBuilder<T> encode(Dynamic<?> input, DynamicOps<T> ops, RecordBuilder<T> prefix) {
            ops.getMapValues(input.convert(ops).getValue())
                    .getOrThrow()
                    .forEach(field -> prefix.add(field.getFirst(), field.getSecond()));
            return prefix;
        }
    };
    private static final TypeRegistry<TaskType<?>> TASK_TYPES = new TypeRegistry<>();
    private static final TypeRegistry<RewardType<?>> REWARD_TYPES = new TypeRegistry<>();

    static {
        for (Path fragment : FixturePackTest.jsonFiles(FixturePackTest.classpathFolder("task"))) {
            TASK_TYPES.register(new TaskType<>(typeId(fragment), FIELDS, new TaskShape.Manual<>(), false, List.of()));
        }
        for (Path fragment : FixturePackTest.jsonFiles(FixturePackTest.classpathFolder("reward"))) {
            ResourceLocation id = typeId(fragment);
            if (!id.equals(ChoiceReward.ID) && !id.equals(RandomReward.ID)) {
                REWARD_TYPES.register(new RewardType<>(id, FIELDS, false, List.of()));
            }
        }
        REWARD_TYPES.register(ChoiceReward.ID, ChoiceReward::type);
        REWARD_TYPES.register(RandomReward.ID, RandomReward::type);
    }

    @TempDir
    Path folder;

    private static ResourceLocation typeId(Path fragment) {
        String file = fragment.getFileName().toString();
        return ResourceLocation.fromNamespaceAndPath("customquesting", file.substring(0, file.length() - 5));
    }

    private static Codec<?> codecFor(String kind, boolean experimental) {
        return switch (kind) {
            case "book" -> Book.CODEC;
            case "chapter" -> Chapter.CODEC;
            case "quest" -> Quest.codec(TASK_TYPES, REWARD_TYPES, experimental);
            default -> throw new IllegalArgumentException("No codec for " + kind);
        };
    }

    private static DataResult<?> decode(String kind, Path file, boolean experimental) {
        return codecFor(kind, experimental).parse(JsonOps.INSTANCE, JsonParser.parseString(FixturePackTest.read(file)));
    }

    private static boolean bookIsExperimental() {
        return Book.CODEC
                .parse(
                        JsonOps.INSTANCE,
                        JsonParser.parseString(FixturePackTest.read(FixturePackTest.PACK.resolve("book/main.json"))))
                .getOrThrow()
                .experimental();
    }

    @TestFactory
    Stream<DynamicTest> everyCanonicalFileDecodes() {
        boolean experimental = bookIsExperimental();
        return FixturePackTest.jsonFiles(FixturePackTest.PACK).stream()
                .map(file -> DynamicTest.dynamicTest(FixturePackTest.fileName(file), () -> {
                    DataResult<?> result = decode(FixturePackTest.kindOf(file), file, experimental);
                    assertTrue(
                            result.isSuccess(),
                            () -> result.error().orElseThrow().message());
                }));
    }

    @TestFactory
    Stream<DynamicTest> everyCanonicalFileWritesBackToItsBytes() {
        boolean experimental = bookIsExperimental();
        return FixturePackTest.jsonFiles(FixturePackTest.PACK).stream()
                .map(file -> DynamicTest.dynamicTest(FixturePackTest.fileName(file), () -> {
                    String kind = FixturePackTest.kindOf(file);
                    Path written = folder.resolve(FixturePackTest.fileName(file).replace('/', '_'));
                    Files.copy(file, written);
                    decodeAndWrite(codecFor(kind, experimental), kind, file, written);
                    assertEquals(FixturePackTest.read(file), FixturePackTest.read(written));
                    assertTrue(Files.notExists(written.resolveSibling(written.getFileName() + ".tmp")));
                }));
    }

    private static <A> void decodeAndWrite(Codec<A> codec, String kind, Path from, Path to) {
        A value = codec.parse(JsonOps.INSTANCE, JsonParser.parseString(FixturePackTest.read(from)))
                .getOrThrow();
        CanonicalWriter.write(to, kind + ".json", codec, value);
    }

    // Needs the other quests in the pack, so QuestIndex finds it after decoding. The quest goes into a canonical
    // chapter under its file name.
    private static DecodeError linkIntoCanonicalPack(Path invalidQuest) {
        boolean experimental = bookIsExperimental();
        Map<ResourceLocation, Book> books = new HashMap<>();
        Map<ResourceLocation, Chapter> chapters = new HashMap<>();
        Map<ResourceLocation, Quest> quests = new HashMap<>();
        for (Path file : FixturePackTest.jsonFiles(FixturePackTest.PACK)) {
            String kind = FixturePackTest.kindOf(file);
            String path = FixturePackTest.PACK
                    .resolve(kind)
                    .relativize(file)
                    .toString()
                    .replace(File.separatorChar, '/')
                    .replace(".json", "");
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("examplepack", path);
            Object decoded = decode(kind, file, experimental).getOrThrow();
            switch (decoded) {
                case Book book -> books.put(id, book);
                case Chapter chapter -> chapters.put(id, chapter);
                case Quest quest -> quests.put(id, quest);
                default -> throw new IllegalStateException("No map for " + kind);
            }
        }
        String name = invalidQuest.getFileName().toString().replace(".json", "");
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("examplepack", "getting_started/" + name);
        quests.put(id, (Quest) decode("quest", invalidQuest, false).getOrThrow());
        QuestIndex index = new QuestIndex(books, chapters, quests, List.of());
        return index.problems(index.indexOf(id)).getFirst();
    }

    @TestFactory
    Stream<DynamicTest> everyInvalidFileFailsAtItsPath() {
        Path invalid = FixturePackTest.FIXTURES.resolve("invalid");
        List<Path> files = FixturePackTest.jsonFiles(invalid).stream()
                .filter(file -> !file.toString().endsWith(".expected.json"))
                .toList();
        assertNotEquals(List.of(), files);
        return files.stream()
                .map(file -> DynamicTest.dynamicTest(FixturePackTest.fileName(file), () -> {
                    String kind = invalid.relativize(file).getName(0).toString();
                    JsonObject expected = JsonParser.parseString(FixturePackTest.read(file.resolveSibling(
                                    file.getFileName().toString().replace(".json", ".expected.json"))))
                            .getAsJsonObject();
                    String reason = expected.get("reason").getAsString();
                    DataResult<?> result = decode(kind, file, false);
                    DecodeError error = reason.equals("unknown_dependency")
                            ? linkIntoCanonicalPack(file)
                            : DecodeError.of(result.error().orElseThrow());
                    assertEquals(expected.get("path").getAsString(), error.path());
                    // The codec doesn't tell a wrong JSON type from any other bad value; the schema does.
                    String codecReason = reason.equals("wrong_type") ? "invalid_value" : reason;
                    assertEquals("customquesting.error." + codecReason, error.translationKey());
                }));
    }
}
