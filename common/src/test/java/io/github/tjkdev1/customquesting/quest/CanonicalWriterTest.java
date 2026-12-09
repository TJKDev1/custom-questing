package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CanonicalWriterTest {
    private static final SchemaKeyOrder ORDER = new SchemaKeyOrder(node -> {});

    private static String text(Object value) {
        return CanonicalWriter.text(ORDER.canonical(value, null));
    }

    @Test
    void numbersWriteAsJsonStringifyWritesThem() {
        assertEquals(
                "[\n  4,\n  1.5,\n  0.1,\n  10000000,\n  100,\n  0,\n  0.000025\n]\n",
                text(List.of(4.0F, 1.5F, 0.1F, 1.0E7F, 100, -0.0F, 2.5E-5)));
    }

    @Test
    void numbersOutsideThePlainRangeUseExponentForm() {
        assertEquals(
                "[\n  0.000001,\n  1e-7,\n  -1.5e-7,\n  100000000000000000000,\n  1e+21,\n  1.5e+21\n]\n",
                text(List.of(1.0E-6, 1.0E-7, -1.5E-7, 1.0E20, 1.0E21, 1.5E21)));
    }

    @Test
    void stringsEscapeWhatJsonStringifyEscapes() {
        assertEquals("[\n  \"\\\"\\\\\\b\\f\\n\\r\\t\\u001f<é\"\n]\n", text(List.of("\"\\\b\f\n\r\t\u001f<é")));
    }

    @Test
    void onlyUnpairedSurrogatesAreEscaped() {
        assertEquals("[\n  \"😀 \\ud83d \\ude00 \\ude00\\ud83d\"\n]\n", text(List.of("😀 \uD83D \uDE00 \uDE00\uD83D")));
    }

    @Test
    void emptyArraysAndObjectsStayOnOneLine() {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("list", List.of());
        value.put("object", Map.of());
        value.put("flag", true);
        assertEquals("{\n  \"list\": [],\n  \"object\": {},\n  \"flag\": true\n}\n", text(value));
    }

    @Test
    void numbersAFloatCantHoldWriteBackUnchanged(@TempDir Path folder) {
        String json = """
                {
                  "title": "Iron",
                  "position": [
                    3.3333333333333335,
                    16777217
                  ],
                  "size": 1.1
                }
                """;
        Codec<Quest> codec = Quest.codec(new TypeRegistry<>(), new TypeRegistry<>(), false);
        Path file = folder.resolve("quest.json");

        CanonicalWriter.write(
                file,
                "quest.json",
                codec,
                codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow());

        assertEquals(json, FixturePackTest.read(file));
    }

    @Test
    void failedWriteLeavesNoTemporaryFile(@TempDir Path folder) throws IOException {
        Path chapterFile = FixturePackTest.PACK.resolve("chapter/farming.json");
        Chapter chapter = Chapter.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(FixturePackTest.read(chapterFile)))
                .getOrThrow();
        // A folder that isn't empty can't be renamed over.
        Path target = folder.resolve("farming.json");
        Files.createDirectories(target.resolve("child"));

        assertThrows(
                UncheckedIOException.class,
                () -> CanonicalWriter.write(target, "chapter.json", Chapter.CODEC, chapter));
        try (Stream<Path> files = Files.list(folder)) {
            assertEquals(List.of(target), files.toList());
        }
    }
}
