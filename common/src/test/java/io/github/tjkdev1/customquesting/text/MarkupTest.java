package io.github.tjkdev1.customquesting.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

// The cases are in markup/parse.json, in a form the web editor's tests can read.
class MarkupTest {
    @TestFactory
    Stream<DynamicTest> parsesEveryFixtureCase() throws IOException {
        JsonObject fixtures;
        try (InputStream stream = Objects.requireNonNull(MarkupTest.class.getResourceAsStream("/markup/parse.json"));
                var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            fixtures = JsonParser.parseReader(reader).getAsJsonObject();
        }
        return fixtures.getAsJsonArray("cases").asList().stream()
                .map(JsonElement::getAsJsonObject)
                .map(fixture -> DynamicTest.dynamicTest(
                        fixture.get("name").getAsString(),
                        () -> assertEquals(
                                fixture.get("blocks"),
                                encode(Markup.parse(fixture.get("text").getAsString())))));
    }

    @Test
    void tagRunKeepsTheTagAsWritten() {
        assertEquals(
                List.of(new Block.Paragraph(List.of(new Run.Tag(
                        new TextTag.Image(ResourceLocation.parse("a:b.png"), 8),
                        "<image:a:b.png  width=08>",
                        false,
                        false)))),
                Markup.parse("<image:a:b.png  width=08>"));
    }

    private static JsonArray encode(List<Block> blocks) {
        var array = new JsonArray();
        for (Block block : blocks) {
            var object = new JsonObject();
            switch (block) {
                case Block.Paragraph paragraph -> object.addProperty("type", "paragraph");
                case Block.Bullet bullet -> object.addProperty("type", "bullet");
                case Block.Numbered numbered -> {
                    object.addProperty("type", "numbered");
                    object.addProperty("number", numbered.number());
                }
            }
            var runs = new JsonArray();
            block.runs().forEach(run -> runs.add(encode(run)));
            object.add("runs", runs);
            array.add(object);
        }
        return array;
    }

    private static JsonObject encode(Run run) {
        var object = new JsonObject();
        switch (run) {
            case Run.Text text -> {
                object.addProperty("text", text.text());
                addStyle(object, text.bold(), text.italic());
            }
            case Run.Tag tag -> {
                switch (tag.tag()) {
                    case TextTag.Item item -> {
                        object.addProperty("tag", "item");
                        object.addProperty("id", item.id().toString());
                    }
                    case TextTag.Quest quest -> {
                        object.addProperty("tag", "quest");
                        object.addProperty("id", quest.id().toString());
                    }
                    case TextTag.Image image -> {
                        object.addProperty("tag", "image");
                        object.addProperty("path", image.path().toString());
                        object.addProperty("width", image.width());
                    }
                    case TextTag.Key key -> {
                        object.addProperty("tag", "key");
                        object.addProperty("id", key.id());
                    }
                }
                addStyle(object, tag.bold(), tag.italic());
            }
            case Run.LineBreak lineBreak -> object.addProperty("break", true);
        }
        return object;
    }

    private static void addStyle(JsonObject object, boolean bold, boolean italic) {
        if (bold) {
            object.addProperty("bold", true);
        }
        if (italic) {
            object.addProperty("italic", true);
        }
    }
}
