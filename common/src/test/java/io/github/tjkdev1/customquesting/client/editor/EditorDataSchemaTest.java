package io.github.tjkdev1.customquesting.client.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import io.github.tjkdev1.customquesting.editor.RegistryExport;
import io.github.tjkdev1.customquesting.editor.RegistryExport.AdvancementEntry;
import io.github.tjkdev1.customquesting.editor.RegistryExport.Entry;
import io.github.tjkdev1.customquesting.editor.RegistryExport.RegistryList;
import io.github.tjkdev1.customquesting.editor.RegistryExport.Tag;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class EditorDataSchemaTest {
    private static final SchemaRegistry REGISTRY =
            SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);

    private static <T> List<String> errorPaths(String location, Codec<T> codec, T value) {
        String json = codec.encodeStart(JsonOps.INSTANCE, value).getOrThrow().toString();
        List<Error> errors =
                REGISTRY.getSchema(SchemaLocation.of("classpath:" + location)).validate(json, InputFormat.JSON);
        return errors.stream()
                .map(error -> error.getInstanceLocation().toString())
                .toList();
    }

    @Test
    void exportedRegistriesMatchTheSchema() {
        ResourceLocation oakLog = ResourceLocation.withDefaultNamespace("oak_log");
        var export = new RegistryExport(
                List.of(new RegistryList(
                        ResourceLocation.withDefaultNamespace("item"),
                        List.of(
                                new Entry(oakLog, "Oak Log"),
                                new Entry(ResourceLocation.withDefaultNamespace("air"), null)),
                        List.of(new Tag(ResourceLocation.withDefaultNamespace("logs"), List.of(oakLog))))),
                List.of(
                        new AdvancementEntry(ResourceLocation.withDefaultNamespace("story/root"), "Minecraft"),
                        new AdvancementEntry(ResourceLocation.withDefaultNamespace("recipes/misc/stick"), null)));

        assertEquals(List.of(), errorPaths("editor-data/registries.json", RegistryExport.CODEC, export));
    }

    @Test
    void exportedGlyphWidthsMatchTheSchema() {
        var widths = new GlyphWidths(List.of(new GlyphWidths.Range(0, 31, 0, 0), new GlyphWidths.Range(32, 32, 4, 5)));

        assertEquals(List.of(), errorPaths("editor-data/glyph-widths.json", GlyphWidths.CODEC, widths));
    }

    @Test
    void exportedItemAtlasMatchesTheSchema() {
        var atlas = new ItemAtlas(
                32,
                List.of("item-atlas-0.png"),
                Map.of(ResourceLocation.withDefaultNamespace("stone"), new ItemAtlas.Icon(0, 64, 0)));

        assertEquals(List.of(), errorPaths("editor-data/item-atlas.json", ItemAtlas.CODEC, atlas));
    }
}
