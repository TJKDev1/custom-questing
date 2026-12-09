package io.github.tjkdev1.customquesting.client.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ItemAtlasExportTest {
    private static final int MAGENTA = 0xFFFF00FF;
    private static final int BLACK = 0xFF000000;

    @TempDir
    Path folder;

    @Test
    void iconsFillRowsOf64AndANewImageStartsAfter4096() {
        List<ResourceLocation> ids = IntStream.range(0, 4097)
                .mapToObj(i -> ResourceLocation.withDefaultNamespace("item_" + i))
                .toList();

        ItemAtlas atlas = ItemAtlasExport.atlas(ids);

        assertEquals(32, atlas.iconSize());
        assertEquals(List.of("item-atlas-0.png", "item-atlas-1.png"), atlas.images());
        assertEquals(new ItemAtlas.Icon(0, 0, 0), atlas.items().get(ids.get(0)));
        assertEquals(new ItemAtlas.Icon(0, 32, 0), atlas.items().get(ids.get(1)));
        assertEquals(new ItemAtlas.Icon(0, 2016, 0), atlas.items().get(ids.get(63)));
        assertEquals(new ItemAtlas.Icon(0, 0, 32), atlas.items().get(ids.get(64)));
        assertEquals(new ItemAtlas.Icon(0, 2016, 2016), atlas.items().get(ids.get(4095)));
        assertEquals(new ItemAtlas.Icon(1, 0, 0), atlas.items().get(ids.get(4096)));
    }

    @Test
    void oneImageHoldsUpTo4096Icons() {
        List<ResourceLocation> ids = IntStream.range(0, 4096)
                .mapToObj(i -> ResourceLocation.withDefaultNamespace("item_" + i))
                .toList();

        assertEquals(List.of("item-atlas-0.png"), ItemAtlasExport.atlas(ids).images());
    }

    @Test
    void writtenImageHasStraightAlphaAndPlaceholdersInFailedCells() throws IOException {
        var image = new NativeImage(96, 32, true);
        image.setPixelRGBA(0, 0, 0x80204080);
        image.setPixelRGBA(1, 0, 0xFF102030);
        image.setPixelRGBA(2, 0, 0x01010101);
        Path file = folder.resolve("item-atlas-0.png");

        ItemAtlasExport.writeImage(image, new int[] {1}, file);

        try (InputStream in = Files.newInputStream(file);
                NativeImage written = NativeImage.read(in)) {
            assertEquals(0x804080FF, written.getPixelRGBA(0, 0));
            assertEquals(0xFF102030, written.getPixelRGBA(1, 0));
            assertEquals(0x01FFFFFF, written.getPixelRGBA(2, 0));
            assertEquals(0, written.getPixelRGBA(3, 0));
            assertEquals(MAGENTA, written.getPixelRGBA(32, 0));
            assertEquals(MAGENTA, written.getPixelRGBA(47, 15));
            assertEquals(BLACK, written.getPixelRGBA(48, 0));
            assertEquals(BLACK, written.getPixelRGBA(32, 16));
            assertEquals(MAGENTA, written.getPixelRGBA(48, 16));
            assertEquals(MAGENTA, written.getPixelRGBA(63, 31));
            assertEquals(0, written.getPixelRGBA(64, 0));
        }
    }
}
