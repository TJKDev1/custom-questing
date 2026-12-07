package io.github.tjkdev1.customquesting.client.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.client.editor.GlyphWidths.Range;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

class GlyphWidthsTest {
    // Code points below 'c' are 6 wide and the rest 4; bold adds 1, or 0.5 from 'e' on, as unifont glyphs do.
    private static final StringSplitter SPLITTER = new StringSplitter((codePoint, style) -> {
        float advance = codePoint < 'c' ? 6 : 4;
        float boldOffset = codePoint < 'e' ? 1 : 0.5f;
        return style.isBold() ? advance + boldOffset : advance;
    });

    @Test
    void neighboursWithEqualAdvancesShareARange() {
        GlyphWidths widths = GlyphWidths.measure(SPLITTER, IntStream.rangeClosed('a', 'f'));

        assertEquals(
                List.of(new Range('a', 'b', 6, 7), new Range('c', 'd', 4, 5), new Range('e', 'f', 4, 4.5f)),
                widths.ranges());
    }

    @Test
    void codePointsThatAreNotNeighboursStartNewRanges() {
        GlyphWidths widths = GlyphWidths.measure(SPLITTER, IntStream.of('c', 'd', 'g', 'h'));

        assertEquals(List.of(new Range('c', 'd', 4, 5), new Range('g', 'h', 4, 4.5f)), widths.ranges());
    }

    @Test
    void sectionSignAndSurrogatesAreMeasuredAsGlyphs() {
        var measured = new StringBuilder();
        var recording = new StringSplitter((codePoint, style) -> {
            measured.appendCodePoint(codePoint);
            return 1;
        });

        GlyphWidths.measure(recording, IntStream.of('§', 0xD800));

        assertEquals("§§\uD800\uD800", measured.toString());
    }

    @Test
    void widthReadsPlainOrBoldAdvanceOfTheCoveringRange() {
        GlyphWidths widths = GlyphWidths.measure(SPLITTER, IntStream.rangeClosed('a', 'f'));
        Style bold = Style.EMPTY.withBold(true);

        assertEquals(6, widths.width('a', Style.EMPTY));
        assertEquals(7, widths.width('b', bold));
        assertEquals(4, widths.width('c', Style.EMPTY));
        assertEquals(5, widths.width('d', bold));
        assertEquals(4.5f, widths.width('f', bold));
    }

    @Test
    void widthOfAnUnmeasuredCodePointFailsLoudly() {
        GlyphWidths widths = GlyphWidths.measure(SPLITTER, IntStream.of('c', 'd', 'g'));

        assertThrows(IllegalStateException.class, () -> widths.width('b', Style.EMPTY));
        assertThrows(IllegalStateException.class, () -> widths.width('e', Style.EMPTY));
        assertThrows(IllegalStateException.class, () -> widths.width('h', Style.EMPTY));
    }

    @Test
    void readingRangesThatAreOutOfOrderFails() {
        String ordered = "{\"ranges\": [{\"first\": 1, \"last\": 2, \"advance\": 6, \"bold_advance\": 7},"
                + " {\"first\": 3, \"last\": 3, \"advance\": 4, \"bold_advance\": 5}]}";
        String overlapping = ordered.replace("\"first\": 3", "\"first\": 2");
        String backwards = ordered.replace("\"last\": 2", "\"last\": 0");

        assertTrue(read(ordered).isSuccess());
        assertTrue(read(overlapping).isError());
        assertTrue(read(backwards).isError());
    }

    private static DataResult<GlyphWidths> read(String json) {
        return GlyphWidths.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json));
    }
}
