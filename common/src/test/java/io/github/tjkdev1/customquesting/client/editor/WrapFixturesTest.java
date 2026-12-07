package io.github.tjkdev1.customquesting.client.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tjkdev1.customquesting.client.editor.GlyphWidths.Range;
import io.github.tjkdev1.customquesting.client.editor.WrapFixtures.Case;
import java.util.List;
import net.minecraft.client.StringSplitter;
import org.junit.jupiter.api.Test;

class WrapFixturesTest {
    // Every glyph is 6 wide, 7 in bold, except the space, which is 4.
    private static final StringSplitter SPLITTER =
            new StringSplitter((codePoint, style) -> (codePoint == ' ' ? 4 : 6) + (style.isBold() ? 1 : 0));

    @Test
    void regenerateRewrapsEachCaseAndKeepsItsTextAndWidth() {
        var fixtures = new WrapFixtures(
                new GlyphWidths(List.of()),
                List.of(
                        new Case("words", "ab cd ef", 30, List.of()),
                        new Case("bold", "§lab cd", 20, List.of("stale"))));

        WrapFixtures regenerated = fixtures.regenerate(SPLITTER);

        assertEquals(
                List.of(
                        new Case("words", "ab cd ef", 30, List.of("ab cd", "ef")),
                        new Case("bold", "§lab cd", 20, List.of("§lab", "cd"))),
                regenerated.cases());
    }

    @Test
    void regenerateMeasuresOnlyTheCodePointsTheCasesUse() {
        var fixtures = new WrapFixtures(
                new GlyphWidths(List.of()),
                List.of(new Case("one", "ba a", 100, List.of()), new Case("two", "cz", 100, List.of())));

        WrapFixtures regenerated = fixtures.regenerate(SPLITTER);

        assertEquals(
                List.of(new Range(' ', ' ', 4, 5), new Range('a', 'c', 6, 7), new Range('z', 'z', 6, 7)),
                regenerated.glyphWidths().ranges());
    }
}
