package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class QuestSchemaTest {
    // Loaded by classpath location, so the relative defs.json refs resolve next to the schema.
    private static final SchemaRegistry REGISTRY =
            SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);

    private static Schema schema(String location) {
        return REGISTRY.getSchema(SchemaLocation.of("classpath:" + location));
    }

    private static List<String> errorPaths(String location, String json) {
        List<Error> errors = schema(location).validate(json, InputFormat.JSON);
        return errors.stream()
                .map(error -> error.getInstanceLocation().toString())
                .toList();
    }

    @Test
    void formatDocExampleQuestMatchesTheSchema() {
        String quest = """
                {
                  "title": "Better Tools",
                  "icon": "minecraft:iron_pickaxe",
                  "position": [4, 2],
                  "dependencies": ["examplepack:getting_started/iron"],
                  "description": "Iron mines diamonds. Recipe: <item:minecraft:iron_pickaxe>.",
                  "tasks": [
                    { "id": "pickaxe", "type": "customquesting:item", "item": { "id": "minecraft:iron_pickaxe" } }
                  ],
                  "rewards": [
                    { "id": "torches", "type": "customquesting:item", "item": { "id": "minecraft:torch" }, "count": 16 }
                  ]
                }
                """;

        assertEquals(List.of(), errorPaths("quest.json", quest));
    }

    @Test
    void minimalBookMatchesTheSchema() {
        assertEquals(List.of(), errorPaths("book.json", "{\"format\":1}"));
    }

    @Test
    void minimalChapterMatchesTheSchema() {
        assertEquals(List.of(), errorPaths("chapter.json", "{\"format\":1,\"title\":\"Getting Started\"}"));
    }

    @Test
    void bookWithoutFormatIsRejected() {
        assertEquals(List.of(""), errorPaths("book.json", "{}"));
    }

    @Test
    void taskWithoutIdIsRejectedAtTheTask() {
        List<String> paths =
                errorPaths("quest.json", "{\"title\":\"T\",\"tasks\":[{\"type\":\"customquesting:checkmark\"}]}");

        assertEquals(List.of("/tasks/0"), paths.stream().distinct().toList());
    }

    @Test
    void emptyAnyDependencyIsRejected() {
        List<String> paths = errorPaths("quest.json", "{\"title\":\"T\",\"dependencies\":{\"any\":[]}}");

        assertTrue(paths.contains("/dependencies"), paths.toString());
    }

    @Test
    void choiceInsideARandomRewardIsRejectedAtTheRandomReward() {
        String choice = "{\"id\":\"pick\",\"type\":\"customquesting:choice\",\"rewards\":["
                + "{\"id\":\"a\",\"type\":\"customquesting:xp\",\"levels\":1},"
                + "{\"id\":\"b\",\"type\":\"customquesting:xp\",\"levels\":2}]}";
        String random = "{\"id\":\"roll\",\"type\":\"customquesting:random\",\"rewards\":["
                + "{\"reward\":{\"id\":\"c\",\"type\":\"customquesting:xp\",\"levels\":3}},"
                + "{\"reward\":" + choice + "}]}";
        List<String> paths = errorPaths("quest.json", "{\"title\":\"T\",\"rewards\":[" + random + "]}");

        assertFalse(paths.isEmpty());
        assertTrue(paths.stream().allMatch(path -> path.startsWith("/rewards/0")), paths.toString());
    }

    @Test
    void idWithoutNamespaceIsAccepted() {
        assertEquals(List.of(), errorPaths("quest.json", "{\"title\":\"T\",\"dependencies\":[\"iron\"]}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"id\":\"minecraft:torch\",\"tag\":\"minecraft:logs\"}", "{}"})
    void itemFilterWithBothOrNeitherOfIdAndTagIsRejected(String filter) {
        assertEquals(
                List.of(""),
                errorPaths("defs.json#/$defs/item_filter", filter).stream()
                        .distinct()
                        .toList());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"id\":\"minecraft:torch\"}", "{\"tag\":\"minecraft:logs\"}", "{\"predicate\":{}}"})
    void itemFilterWithIdTagOrPredicateMatchesTheSchema(String filter) {
        assertEquals(List.of(), errorPaths("defs.json#/$defs/item_filter", filter));
    }

    private static String entry(String type, String fields) {
        return "{\"id\":\"e\",\"type\":\"customquesting:" + type + "\""
                + (fields.equals("{}") ? "}" : "," + fields.substring(1));
    }

    private static String questWith(String kind, String type, String fields) {
        return "{\"title\":\"T\",\"" + kind + "s\":[" + entry(type, fields) + "]}";
    }

    private static List<String> fragmentNames(String kind) throws IOException, URISyntaxException {
        URL folder =
                Objects.requireNonNull(QuestSchemaTest.class.getClassLoader().getResource(kind));
        try (Stream<Path> files = Files.list(Path.of(folder.toURI()))) {
            return files.map(file -> file.getFileName().toString().replace(".json", ""))
                    .sorted()
                    .toList();
        }
    }

    @Test
    void everyStableTaskTypeHasAFragmentAndNoOtherDoes() throws IOException, URISyntaxException {
        List<String> expected = Stream.of(
                        "item",
                        "fluid",
                        "energy",
                        "xp",
                        "craft",
                        "kill",
                        "tame",
                        "breed",
                        "block",
                        "break",
                        "use",
                        "interact",
                        "fish",
                        "enchant",
                        "brew",
                        "trade",
                        "location",
                        "criterion",
                        "advancement",
                        "stat",
                        "observe",
                        "checkmark")
                .sorted()
                .toList();

        assertEquals(expected, fragmentNames("task"));
    }

    @Test
    void everyStableRewardTypeHasAFragmentAndNoOtherDoes() throws IOException, URISyntaxException {
        List<String> expected = Stream.of(
                        "item", "xp", "loot_table", "command", "choice", "random", "advancement", "effect")
                .sorted()
                .toList();

        assertEquals(expected, fragmentNames("reward"));
    }

    // A valid and an invalid sample per type. Each invalid sample has an id and a type, so only its fragment rejects
    // it.
    static Stream<Arguments> samples() {
        return Stream.of(
                Arguments.of(
                        "task",
                        "item",
                        "{\"item\":{\"id\":\"minecraft:diamond\"},\"count\":64,\"consume\":true,\"from\":[\"inventory\",\"accessories\"]}",
                        "{\"count\":64}"),
                Arguments.of(
                        "task",
                        "fluid",
                        "{\"fluid\":{\"tag\":\"minecraft:water\"},\"amount\":4000}",
                        "{\"fluid\":{\"id\":\"minecraft:water\",\"tag\":\"minecraft:water\"}}"),
                Arguments.of("task", "energy", "{\"amount\":100000,\"from\":[\"inventory\"]}", "{\"amount\":0}"),
                Arguments.of("task", "xp", "{\"levels\":30,\"consume\":true}", "{\"points\":30}"),
                Arguments.of(
                        "task",
                        "craft",
                        "{\"item\":{\"tag\":\"minecraft:planks\"},\"count\":64,\"distinct\":true,\"automation\":true}",
                        "{\"count\":64}"),
                Arguments.of(
                        "task",
                        "kill",
                        "{\"entity\":{\"id\":\"minecraft:zombie\"},\"count\":10}",
                        "{\"entity\":{\"id\":\"minecraft:zombie\"},\"count\":0}"),
                Arguments.of("task", "tame", "{\"entity\":{\"id\":\"minecraft:wolf\"}}", "{\"entity\":{}}"),
                Arguments.of(
                        "task",
                        "breed",
                        "{\"entity\":{\"predicate\":{\"type\":\"minecraft:cow\"}},\"count\":5}",
                        "{\"parent\":{\"id\":\"minecraft:cow\"}}"),
                Arguments.of(
                        "task",
                        "block",
                        "{\"block\":{\"id\":\"minecraft:crafting_table\"},\"action\":\"place\"}",
                        "{\"action\":\"break\"}"),
                Arguments.of(
                        "task",
                        "break",
                        "{\"block\":{\"tag\":\"minecraft:logs\"},\"count\":64}",
                        "{\"item\":{\"id\":\"minecraft:stone\"}}"),
                Arguments.of(
                        "task",
                        "use",
                        "{\"item\":{\"tag\":\"c:foods\"},\"count\":20,\"distinct\":true}",
                        "{\"item\":{\"tag\":\"#c:foods\"}}"),
                Arguments.of(
                        "task",
                        "interact",
                        "{\"entity\":{\"id\":\"minecraft:sheep\"},\"item\":{\"id\":\"minecraft:shears\"}}",
                        "{\"entity\":\"minecraft:sheep\"}"),
                Arguments.of(
                        "task",
                        "fish",
                        "{\"item\":{\"tag\":\"minecraft:fishes\"},\"count\":5}",
                        "{\"rod\":{\"id\":\"minecraft:fishing_rod\"}}"),
                Arguments.of(
                        "task",
                        "enchant",
                        "{\"item\":{\"id\":\"minecraft:diamond_sword\"},\"min_levels\":30}",
                        "{\"min_levels\":0}"),
                Arguments.of("task", "brew", "{\"potion\":\"minecraft:swiftness\"}", "{\"potion\":\"Swiftness\"}"),
                Arguments.of(
                        "task",
                        "trade",
                        "{\"entity\":{\"id\":\"minecraft:wandering_trader\"},\"item\":{\"id\":\"minecraft:emerald\"}}",
                        "{\"villager\":{\"id\":\"minecraft:villager\"}}"),
                Arguments.of(
                        "task",
                        "location",
                        "{\"dimension\":\"minecraft:the_nether\",\"structure\":{\"id\":\"minecraft:fortress\"}}",
                        "{\"count\":60}"),
                Arguments.of(
                        "task",
                        "criterion",
                        "{\"trigger\":\"minecraft:fishing_rod_hooked\",\"conditions\":{\"item\":{\"items\":\"#minecraft:fishes\"}},\"count\":5}",
                        "{\"conditions\":{}}"),
                Arguments.of(
                        "task",
                        "advancement",
                        "{\"advancement\":\"minecraft:story/mine_diamond\"}",
                        "{\"advancement\":\"minecraft:story/mine_diamond\",\"count\":2}"),
                Arguments.of(
                        "task",
                        "stat",
                        "{\"stat_type\":\"minecraft:mined\",\"stat\":\"minecraft:stone\",\"value\":100}",
                        "{\"stat\":\"minecraft:jump\"}"),
                Arguments.of(
                        "task",
                        "observe",
                        "{\"block\":{\"id\":\"minecraft:end_portal_frame\"}}",
                        "{\"block\":{\"id\":\"minecraft:end_portal_frame\"},\"entity\":{\"id\":\"minecraft:ender_dragon\"}}"),
                Arguments.of("task", "checkmark", "{}", "{\"count\":1}"),
                Arguments.of(
                        "reward",
                        "item",
                        "{\"item\":{\"id\":\"minecraft:torch\"},\"count\":16}",
                        "{\"item\":{\"tag\":\"minecraft:logs\"}}"),
                Arguments.of("reward", "xp", "{\"levels\":5}", "{\"levels\":5,\"points\":100}"),
                Arguments.of("reward", "loot_table", "{\"loot_table\":\"minecraft:chests/simple_dungeon\"}", "{}"),
                Arguments.of("reward", "command", "{\"command\":\"give @s minecraft:diamond\"}", "{\"command\":\"\"}"),
                Arguments.of(
                        "reward",
                        "choice",
                        "{\"rewards\":[{\"id\":\"a\",\"type\":\"customquesting:xp\",\"levels\":1},{\"id\":\"b\",\"type\":\"customquesting:item\",\"item\":{\"id\":\"minecraft:diamond\"}}],\"picks\":1}",
                        "{\"rewards\":[{\"id\":\"a\",\"type\":\"customquesting:xp\",\"levels\":1},{\"id\":\"b\",\"type\":\"customquesting:xp\",\"points\":0}]}"),
                Arguments.of(
                        "reward",
                        "random",
                        "{\"rewards\":[{\"weight\":3,\"reward\":{\"id\":\"a\",\"type\":\"customquesting:xp\",\"levels\":1}},{\"reward\":{\"id\":\"b\",\"type\":\"customquesting:xp\",\"levels\":5}}]}",
                        "{\"rewards\":[{\"weight\":0,\"reward\":{\"id\":\"a\",\"type\":\"customquesting:xp\",\"levels\":1}},{\"reward\":{\"id\":\"b\",\"type\":\"customquesting:xp\",\"levels\":5}}]}"),
                Arguments.of(
                        "reward", "advancement", "{\"advancement\":\"minecraft:story/root\"}", "{\"advancement\":5}"),
                Arguments.of(
                        "reward",
                        "effect",
                        "{\"effect\":\"minecraft:speed\",\"duration\":600,\"amplifier\":1}",
                        "{\"effect\":\"minecraft:speed\",\"duration\":0}"));
    }

    @Test
    void samplesCoverEveryFragment() throws IOException, URISyntaxException {
        List<String> covered = samples()
                .map(sample -> sample.get()[0] + "/" + sample.get()[1])
                .sorted()
                .toList();
        List<String> fragments = Stream.concat(
                        fragmentNames("task").stream().map(name -> "task/" + name),
                        fragmentNames("reward").stream().map(name -> "reward/" + name))
                .sorted()
                .toList();

        assertEquals(fragments, covered);
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("samples")
    void validSampleMatchesItsFragmentAndTheQuestSchema(String kind, String type, String valid, String invalid) {
        assertEquals(List.of(), errorPaths(kind + "/" + type + ".json", entry(type, valid)));
        assertEquals(List.of(), errorPaths("quest.json", questWith(kind, type, valid)));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("samples")
    void invalidSampleIsRejectedAtItsEntry(String kind, String type, String valid, String invalid) {
        List<String> paths = errorPaths("quest.json", questWith(kind, type, invalid));

        assertFalse(paths.isEmpty());
        assertTrue(paths.stream().allMatch(path -> path.startsWith("/" + kind + "s/0")), paths.toString());
    }
}
