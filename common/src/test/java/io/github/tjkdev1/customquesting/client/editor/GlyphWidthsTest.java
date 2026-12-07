package io.github.tjkdev1.customquesting.client.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
        var widths = GlyphWidths.measure(SPLITTER, IntStream.rangeClosed('a', 'f'));

        assertEquals(
                List.of(new Range('a', 'b', 6, 7), new Range('c', 'd', 4, 5), new Range('e', 'f', 4, 4.5f)),
                widths.ranges());
    }

    @Test
    void codePointsThatAreNotNeighboursStartNewRanges() {
        var widths = GlyphWidths.measure(SPLITTER, IntStream.of('c', 'd', 'g', 'h'));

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
        var widths = GlyphWidths.measure(SPLITTER, IntStream.rangeClosed('a', 'f'));
        var bold = Style.EMPTY.withBold(true);

        assertEquals(6, widths.width('a', Style.EMPTY));
        assertEquals(7, widths.width('b', bold));
        assertEquals(4, widths.width('c', Style.EMPTY));
        assertEquals(5, widths.width('d', bold));
        assertEquals(4.5f, widths.width('f', bold));
    }

    @Test
    void widthOfAnUnmeasuredCodePointFailsLoudly() {
        var widths = GlyphWidths.measure(SPLITTER, IntStream.of('c', 'd', 'g'));

        assertThrows(IllegalStateException.class, () -> widths.width('b', Style.EMPTY));
        assertThrows(IllegalStateException.class, () -> widths.width('e', Style.EMPTY));
        assertThrows(IllegalStateException.class, () -> widths.width('h', Style.EMPTY));
    }
}
