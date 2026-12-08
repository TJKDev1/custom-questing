package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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

        assertEquals(List.of("/tasks/0"), paths);
    }

    @Test
    void emptyAnyDependencyIsRejected() {
        List<String> paths = errorPaths("quest.json", "{\"title\":\"T\",\"dependencies\":{\"any\":[]}}");

        assertTrue(paths.contains("/dependencies"), paths.toString());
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
}
