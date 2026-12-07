package io.github.tjkdev1.customquesting.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tjkdev1.customquesting.client.render.GlyphAdvances;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

class TextLayoutTest {
    private static final int COMBINING_ACUTE = 0x301;
    // Letters are 6 pixels wide, spaces 4, and the combining accent 0, as in Minecraft's default font.
    static final GlyphAdvances WIDTHS = codePoint -> switch (codePoint) {
        case ' ' -> 4;
        case COMBINING_ACUTE -> 0;
        default -> 6;
    };

    private final TextLayout layout = new TextLayout(WIDTHS);

    @Test
    void emptyTextHasOneEmptyLine() {
        assertEquals(List.of("0-0"), lines());

        layout.layout("", 50);
        assertEquals(List.of("0-0"), lines());
    }

    @Test
    void breaksAfterTheLastSpaceThatFits() {
        layout.layout("hello world foo", 60);

        assertEquals(List.of("0-5", "6-15"), lines());
    }

    @Test
    void lineBreaksEndLinesAndTrailingBreakAddsAnEmptyLine() {
        layout.layout("ab\n\ncd\n", 60);

        assertEquals(List.of("0-2", "3-3", "4-6", "7-7"), lines());
    }

    @Test
    void wordLongerThanTheLineBreaksInsideIt() {
        layout.layout("abcdefghij", 30);

        assertEquals(List.of("0-5", "5-10"), lines());
    }

    @Test
    void lineWithoutVisibleCharactersTakesOneCharacterEvenIfTooWide() {
        layout.layout("ab", 0);
        assertEquals(List.of("0-1", "1-2"), lines());

        layout.layout("\u0301ab", 5);
        assertEquals(List.of("0-2", "2-3"), lines());
    }

    @Test
    void surrogatePairsAreNeverSplit() {
        layout.layout("😀😀", 6);

        assertEquals(List.of("0-2", "2-4"), lines());
        assertEquals(0, layout.x(2));
        assertEquals(6, layout.x(4));
        assertEquals(2, layout.indexAt(1, 2));
        assertEquals(4, layout.indexAt(1, 4));
    }

    @Test
    void caretEndOfASplitWordStopsBeforeTheLastCharacter() {
        layout.layout("abcde😀fgh\nij", 36);

        assertEquals(5, layout.caretEnd(0));
        assertEquals(5, layout.indexAt(0, 100));
        assertEquals(10, layout.caretEnd(1));
        assertEquals(13, layout.caretEnd(2));

        layout.layout("😀😀", 6);
        assertEquals(0, layout.caretEnd(0));
        assertEquals(4, layout.caretEnd(1));
    }

    @Test
    void indexBetweenTwoPartsOfASplitWordBelongsToTheSecondLine() {
        layout.layout("abcdefghij", 30);

        assertEquals(0, layout.lineOf(4));
        assertEquals(1, layout.lineOf(5));
        assertEquals(1, layout.lineOf(10));
        assertEquals(0, layout.x(5));
    }

    @Test
    void lineOfFindsTheLineByBinarySearch() {
        layout.layout("a\nb\nc\nd\ne\nf\ng", 60);

        for (int line = 0; line < 7; line++) {
            assertEquals(line, layout.lineOf(line * 2));
            assertEquals(line, layout.lineOf(line * 2 + 1));
        }
    }

    @Test
    void xIsTheWidthFromTheLineStartAndStopsAtTheLineEnd() {
        layout.layout("hello world foo", 60);

        assertEquals(0, layout.x(0));
        assertEquals(18, layout.x(3));
        assertEquals(30, layout.x(5));
        assertEquals(0, layout.x(6));
        assertEquals(64, layout.width(0, 11));
    }

    @Test
    void indexAtRoundsToTheNearestCharacterEdge() {
        layout.layout("hello world foo", 60);

        assertEquals(0, layout.indexAt(0, -5));
        assertEquals(0, layout.indexAt(0, 2.9f));
        assertEquals(1, layout.indexAt(0, 3));
        assertEquals(5, layout.indexAt(0, 100));
        assertEquals(8, layout.indexAt(1, 12));
    }

    // Our layout must break plain text exactly where vanilla does, so the in-game editor wraps like every other
    // Minecraft text box.
    @Test
    void breaksMatchVanillaStringSplitter() {
        StringSplitter splitter = new StringSplitter((codePoint, style) -> WIDTHS.advance(codePoint));
        Random random = new Random(9);
        String alphabet = "abc  \n\u0301";
        for (int sample = 0; sample < 500; sample++) {
            StringBuilder text = new StringBuilder();
            int length = random.nextInt(60);
            for (int i = 0; i < length; i++) {
                text.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            int width = random.nextInt(70);
            List<String> vanilla = new ArrayList<>();
            splitter.splitLines(
                    text.toString(), width, Style.EMPTY, false, (style, start, end) -> vanilla.add(start + "-" + end));
            if (text.isEmpty() || text.charAt(text.length() - 1) == '\n') {
                vanilla.add(text.length() + "-" + text.length());
            }

            layout.layout(text.toString(), width);

            assertEquals(vanilla, lines(), () -> "\"" + text + "\" at width " + width);
        }
    }

    private List<String> lines() {
        List<String> lines = new ArrayList<>();
        for (int line = 0; line < layout.lineCount(); line++) {
            lines.add(layout.lineStart(line) + "-" + layout.lineEnd(line));
        }
        return lines;
    }
}
