package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Unit;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import java.io.File;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

// No task or reward type is registered yet, so these tests register each type that has a schema fragment with a codec
// that reads none of its fields. Each task and reward issue replaces its placeholder with the real type.
class FixtureDecodeTest {
    private static final TypeRegistry<TaskType<?>> TASK_TYPES = new TypeRegistry<>();
    private static final TypeRegistry<RewardType<?>> REWARD_TYPES = new TypeRegistry<>();

    static {
        for (Path fragment : FixturePackTest.jsonFiles(FixturePackTest.classpathFolder("task"))) {
            TASK_TYPES.register(new TaskType<>(typeId(fragment), MapCodec.unit(Unit.INSTANCE), false, List.of()));
        }
        for (Path fragment : FixturePackTest.jsonFiles(FixturePackTest.classpathFolder("reward"))) {
            REWARD_TYPES.register(new RewardType<>(typeId(fragment), MapCodec.unit(Unit.INSTANCE), false, List.of()));
        }
    }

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
    Stream<DynamicTest> canonicalBookAndChaptersEncodeBackToTheirFiles() {
        return FixturePackTest.jsonFiles(FixturePackTest.PACK).stream()
                .filter(file -> !FixturePackTest.kindOf(file).equals("quest"))
                .map(file -> DynamicTest.dynamicTest(FixturePackTest.fileName(file), () -> {
                    JsonElement json = JsonParser.parseString(FixturePackTest.read(file));
                    assertEquals(json, roundTrip(codecFor(FixturePackTest.kindOf(file), true), json));
                }));
    }

    private static <A> JsonElement roundTrip(Codec<A> codec, JsonElement json) {
        return codec.encodeStart(
                        JsonOps.INSTANCE, codec.parse(JsonOps.INSTANCE, json).getOrThrow())
                .getOrThrow();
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
