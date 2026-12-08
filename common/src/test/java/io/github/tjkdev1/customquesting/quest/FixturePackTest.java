package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

// format/fixtures/canonical/ is a pack in canonical form that uses every schema field and type; the Java and
// TypeScript writers must give back its bytes. Each file in format/fixtures/invalid/<kind>/ is bad data, and its
// .expected.json sidecar names the JSON path and the reason the loader reports.
class FixturePackTest {
    private static final SchemaRegistry REGISTRY =
            SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
    // Writes what JSON.stringify(value, null, 2) writes, so the editor's writer can produce the same bytes.
    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Path FIXTURES =
            Objects.requireNonNull(classpathFolder("canonical").getParent());
    private static final Path PACK = FIXTURES.resolve("canonical/data/examplepack/customquesting");

    private static Path classpathFolder(String name) {
        try {
            return Path.of(Objects.requireNonNull(FixturePackTest.class.getResource("/" + name))
                    .toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Path> jsonFiles(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(file -> file.toString().endsWith(".json"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // book, chapter or quest: the folder under data/<namespace>/customquesting/.
    private static String kindOf(Path canonicalFile) {
        return PACK.relativize(canonicalFile).getName(0).toString();
    }

    // The path the loader reports: a missing field's path is where it should be.
    private static String pathOf(Error error) {
        String location = error.getInstanceLocation().toString();
        return error.getKeyword().equals("required") ? location + "/" + error.getProperty() : location;
    }

    private static List<String> errors(String kind, String json) {
        return REGISTRY
                .getSchema(SchemaLocation.of("classpath:" + kind + ".json"))
                .validate(json, InputFormat.JSON)
                .stream()
                .map(error -> error.getKeyword() + " " + pathOf(error))
                .distinct()
                .toList();
    }

    private static String fileName(Path file) {
        return FIXTURES.relativize(file).toString().replace('\\', '/');
    }

    @TestFactory
    Stream<DynamicTest> everyCanonicalFileMatchesItsSchema() {
        return jsonFiles(PACK).stream()
                .map(file -> DynamicTest.dynamicTest(
                        fileName(file), () -> assertEquals(List.of(), errors(kindOf(file), read(file)))));
    }

    @TestFactory
    Stream<DynamicTest> everyCanonicalFileIsInCanonicalForm() {
        var order = new SchemaKeyOrder();
        return jsonFiles(PACK).stream()
                .map(file -> DynamicTest.dynamicTest(fileName(file), () -> {
                    String text = read(file);
                    JsonElement canonical =
                            order.canonical(JsonParser.parseString(text), order.root(kindOf(file) + ".json"));
                    assertEquals(GSON.toJson(canonical) + "\n", text);
                }));
    }

    @Test
    void canonicalPackUsesEverySchemaFileAndField() {
        var order = new SchemaKeyOrder();
        for (Path file : jsonFiles(PACK)) {
            order.canonical(JsonParser.parseString(read(file)), order.root(kindOf(file) + ".json"));
        }
        Set<String> declared = new TreeSet<>();
        for (String file : List.of("book.json", "chapter.json", "quest.json", "defs.json")) {
            declare("/" + file, "", SchemaKeyOrder.load("/" + file), declared);
        }
        for (String kind : List.of("task", "reward")) {
            for (Path fragment : jsonFiles(classpathFolder(kind))) {
                String file = "/" + kind + "/" + fragment.getFileName();
                declare(file, "", SchemaKeyOrder.load(file), declared);
            }
        }

        declared.removeAll(order.used);
        assertEquals(Set.of(), declared);
    }

    // Adds the file and every property it declares, leaving out the const properties if dispatches on.
    private static void declare(String file, String pointer, JsonElement schema, Set<String> declared) {
        declared.add(file);
        if (schema instanceof JsonObject object) {
            object.entrySet().stream()
                    .filter(entry -> !entry.getKey().equals("if"))
                    .forEach(entry -> {
                        String child = pointer + "/" + entry.getKey();
                        if (entry.getKey().equals("properties")) {
                            entry.getValue()
                                    .getAsJsonObject()
                                    .keySet()
                                    .forEach(property -> declared.add(file + "#" + child + "/" + property));
                        }
                        declare(file, child, entry.getValue(), declared);
                    });
        } else if (schema instanceof JsonArray array) {
            for (int i = 0; i < array.size(); i++) {
                declare(file, pointer + "/" + i, array.get(i), declared);
            }
        }
    }

    @TestFactory
    Stream<DynamicTest> everyInvalidFileIsBadForItsStatedReason() {
        List<Path> files = jsonFiles(FIXTURES.resolve("invalid")).stream()
                .filter(file -> !file.toString().endsWith(".expected.json"))
                .toList();
        assertNotEquals(List.of(), files);
        return files.stream()
                .map(file -> DynamicTest.dynamicTest(fileName(file), () -> {
                    String kind = FIXTURES.resolve("invalid")
                            .relativize(file)
                            .getName(0)
                            .toString();
                    JsonObject expected = JsonParser.parseString(read(file.resolveSibling(
                                    file.getFileName().toString().replace(".json", ".expected.json"))))
                            .getAsJsonObject();
                    String path = expected.get("path").getAsString();
                    String reason = expected.get("reason").getAsString();
                    String text = read(file);
                    JsonElement root = JsonParser.parseString(text);
                    switch (reason) {
                        case "missing_field" -> assertEquals(List.of("required " + path), errors(kind, text));
                        case "wrong_type" -> assertEquals(List.of("type " + path), errors(kind, text));
                        default -> {
                            // The schema can't see these, so the loader reports them. The file is valid apart from
                            // them.
                            assertEquals(List.of(), errors(kind, text));
                            assertLoaderReason(reason, root, path);
                        }
                    }
                }));
    }

    // Checks that the value at path is bad for the reason given, so the fixture can't drift into being valid.
    private static void assertLoaderReason(String reason, JsonElement root, String path) {
        JsonElement value = at(root, path);
        List<String> segments = List.of(path.substring(1).split("/", -1));
        switch (reason) {
            case "unknown_type" -> {
                // tasks or rewards: the fragment folder plus s.
                String list = segments.getFirst();
                var type = ResourceLocation.parse(value.getAsString());
                assertNull(
                        FixturePackTest.class.getResource(
                                "/" + list.substring(0, list.length() - 1) + "/" + type.getPath() + ".json"),
                        type.toString());
            }
            case "duplicate_id" -> {
                // path is /<list>/<index>/id.
                JsonArray entries = at(root, "/" + segments.getFirst()).getAsJsonArray();
                int index = Integer.parseInt(segments.get(1));
                assertTrue(
                        entries.asList().subList(0, index).stream()
                                .anyMatch(entry ->
                                        entry.getAsJsonObject().get("id").equals(value)),
                        path);
            }
            case "unknown_dependency" -> {
                var id = ResourceLocation.parse(value.getAsString());
                assertTrue(
                        Files.notExists(FIXTURES.resolve("canonical/data/" + id.getNamespace()
                                + "/customquesting/quest/" + id.getPath() + ".json")),
                        id.toString());
            }
            case "newer_format" -> {
                int bookFormat = JsonParser.parseString(read(PACK.resolve("book/main.json")))
                        .getAsJsonObject()
                        .get("format")
                        .getAsInt();
                assertTrue(value.getAsInt() > bookFormat, path);
            }
            default -> throw new AssertionError("Unknown reason " + reason);
        }
    }

    private static JsonElement at(JsonElement root, String path) {
        JsonElement value = root;
        for (String segment : path.substring(1).split("/", -1)) {
            value = value.isJsonArray()
                    ? value.getAsJsonArray().get(Integer.parseInt(segment))
                    : value.getAsJsonObject().get(segment);
        }
        return value;
    }
}
