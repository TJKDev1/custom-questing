package io.github.tjkdev1.customquesting.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tjkdev1.customquesting.text.Block;
import io.github.tjkdev1.customquesting.text.Markup;
import io.github.tjkdev1.customquesting.text.Run;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

class FtbTextTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final HolderLookup.Provider REGISTRIES =
            HolderLookup.Provider.create(Stream.of(BuiltInRegistries.ITEM.asLookup()));

    private final Set<String> problems = new LinkedHashSet<>();

    private String markup(String... lines) {
        return FtbText.markup(List.of(lines), REGISTRIES, problems::add);
    }

    @Test
    void boldAndItalicCodesBecomeStarsThatParseBack() {
        String markup = markup("A &lbold &oword&r here");

        assertEquals("A **bold** ***word*** here", markup);
        assertEquals(
                List.of(new Block.Paragraph(List.of(
                        new Run.Text("A ", false, false),
                        new Run.Text("bold", true, false),
                        new Run.Text(" ", false, false),
                        new Run.Text("word", true, true),
                        new Run.Text(" here", false, false)))),
                Markup.parse(markup));
        assertEquals(Set.of(), problems);
    }

    @Test
    void emphasisThatChangesWithNoSpaceBetweenKeepsOnlyTheFirstRun() {
        String markup = markup("&lBold&oBoth&r and &oit&lboth");

        assertEquals("**Bold**Both and *it*both", markup);
        assertEquals(
                List.of(new Block.Paragraph(List.of(
                        new Run.Text("Bold", true, false),
                        new Run.Text("Both and ", false, false),
                        new Run.Text("it", false, true),
                        new Run.Text("both", false, false)))),
                Markup.parse(markup));
        assertEquals(Set.of("bold or italic that changes with no space between dropped"), problems);
    }

    @Test
    void lineThatReadsAsAListItemIsReported() {
        String markup = markup("- first", "second", "", "Plain");

        assertEquals("- first\nsecond\n\nPlain", markup);
        assertEquals(
                List.of(
                        new Block.Bullet(List.of(
                                new Run.Text("first", false, false),
                                new Run.LineBreak(),
                                new Run.Text("second", false, false))),
                        new Block.Paragraph(List.of(new Run.Text("Plain", false, false)))),
                Markup.parse(markup));
        assertEquals(
                Set.of("line starting with - or a number became a list item, which the next line joins"), problems);
    }

    @Test
    void backslashMakesTheNextCharacterLiteralEvenAfterAnotherBackslash() {
        assertEquals("\\\\&lBold", markup("\\\\&lBold"));
    }

    @Test
    void fourBackslashesKeepThreeAndTheAmpersandAsFtbQuestsShowsThem() {
        assertEquals("a\\\\\\\\\\\\&lb", markup("a\\\\\\\\&lb"));
    }

    @Test
    void ampersandBeforeASpaceStaysText() {
        assertEquals("Salt & **pepper**", markup("Salt & &lpepper"));
        assertEquals(Set.of("& before a space kept as text"), problems);
    }

    @Test
    void markupCharactersInTextAreEscaped() {
        assertEquals("2\\*2 \\<b> a\\\\\\\\b", markup("2*2 <b> a\\\\b"));
    }

    @Test
    void textWithoutCodesKeepsItsBackslashes() {
        assertEquals("C:\\\\x", markup("C:\\x"));
    }

    @Test
    void escapedAmpersandIsText() {
        assertEquals("Salt & pepper", markup("Salt \\& pepper"));
        assertEquals(Set.of(), problems);
    }

    @Test
    void colorsAreDroppedAndReported() {
        assertEquals("red and **bold**", markup("&cred &aand &l&#00FF00bold"));
        assertEquals(Set.of("& codes other than &l, &o and &r dropped", "colors dropped"), problems);
    }

    @Test
    void linesStayLinesAndPageBreaksBecomeBlankLines() {
        assertEquals("one\n\ntwo\n\nthree", markup("one", "", "two", "{@pagebreak}", "three"));
        assertEquals(Set.of("page break became a blank line"), problems);
    }

    @Test
    void escapedNewlineBreaksTheLine() {
        assertEquals("one\ntwo", markup("one\\ntwo"));
    }

    @Test
    void imageLineBecomesAnImageTagWithItsWidth() {
        assertEquals("<image:ftbquests:textures/a.png width=40>", markup("{image:ftbquests:textures/a.png width:40}"));
        assertEquals(Set.of(), problems);
        assertEquals("<image:minecraft:b.png width=100>", markup("{image:minecraft:b.png height:20 align:left}"));
        assertEquals(Set.of("image minecraft:b.png kept only its width"), problems);
    }

    @Test
    void urlLinkKeepsItsText() {
        assertEquals("see **the wiki**", markup("see &l{open_url:https://example.com text:the%20wiki}"));
        assertEquals(Set.of("link to https://example.com became plain text"), problems);
    }

    @Test
    void translationKeySubstituteIsKeptAsText() {
        assertEquals("a pack.key b", markup("a {pack.key} b"));
        assertEquals(Set.of("translation key {pack.key} kept as text"), problems);
    }

    @Test
    void rawJsonTextKeepsItsWords() {
        assertEquals("Hello world", markup("{\"text\":\"Hello \",\"extra\":[{\"text\":\"world\",\"bold\":true}]}"));
        assertEquals(Set.of("raw JSON text lost its formatting"), problems);
    }

    @Test
    void ftbContentLinesAreDropped() {
        assertEquals("", markup("{\"ftb:custom\":\"item\",\"item\":{\"id\":\"minecraft:stone\"}}"));
        assertEquals(1, problems.size());
    }

    @Test
    void unicodeEscapesAreDecoded() {
        assertEquals("café", markup("caf\\u00e9"));
    }

    @Test
    void plainTextDropsEmphasis() {
        assertEquals("Iron Age", FtbText.plain("&lIron&r Age", REGISTRIES, problems::add));
        assertEquals(Set.of("bold and italic dropped"), problems);
    }
}
