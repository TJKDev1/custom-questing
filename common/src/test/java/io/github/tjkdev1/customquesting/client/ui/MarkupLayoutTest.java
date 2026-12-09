package io.github.tjkdev1.customquesting.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.tjkdev1.customquesting.client.ui.MarkupLayout.Image;
import io.github.tjkdev1.customquesting.client.ui.MarkupLayout.Item;
import io.github.tjkdev1.customquesting.client.ui.MarkupLayout.QuestLink;
import io.github.tjkdev1.customquesting.client.ui.MarkupLayout.Text;
import io.github.tjkdev1.customquesting.text.Markup;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class MarkupLayoutTest {
    private static final ResourceLocation STONE = ResourceLocation.parse("minecraft:stone");
    private static final ResourceLocation IRON_QUEST = ResourceLocation.parse("examplepack:iron");
    private static final ResourceLocation MAP = ResourceLocation.parse("examplepack:map.png");

    private static final ResourceLocation SECRET_QUEST = ResourceLocation.parse("examplepack:secret");

    private final Map<ResourceLocation, String> titles =
            new HashMap<>(Map.of(IRON_QUEST, "Get iron", SECRET_QUEST, "Secret"));
    private final Set<ResourceLocation> hidden = new HashSet<>(Set.of(SECRET_QUEST));

    // Glyphs as in TextLayoutTest, one pixel wider in bold. Images are half as tall as wide.
    private final MarkupSources sources = new MarkupSources() {
        @Override
        public float advance(int codePoint, boolean bold) {
            return TextLayoutTest.WIDTHS.advance(codePoint) + (bold ? 1 : 0);
        }

        @Override
        public Optional<String> questTitle(ResourceLocation quest) {
            return Optional.ofNullable(titles.get(quest));
        }

        @Override
        public boolean canSee(ResourceLocation quest) {
            return !hidden.contains(quest);
        }

        @Override
        public Optional<String> keyName(String key) {
            return key.equals("key.jump") ? Optional.of("Space") : Optional.empty();
        }

        @Override
        public int imageHeight(ResourceLocation image, int width) {
            return width / 2;
        }
    };

    private MarkupLayout layout(String text, int width) {
        return MarkupLayout.of(Markup.parse(text), width, sources);
    }

    @Test
    void emptyTextHasNoPiecesAndNoHeight() {
        assertEquals(new MarkupLayout(List.of(), 0), layout("", 100));
    }

    @Test
    void breaksAfterTheLastSpaceThatFits() {
        assertEquals(
                new MarkupLayout(
                        List.of(new Text("hello", 0, 0, false, false), new Text("world foo", 0, 9, false, false)), 18),
                layout("hello world foo", 60));
    }

    @Test
    void wordLongerThanTheLineBreaksInsideIt() {
        assertEquals(
                new MarkupLayout(
                        List.of(new Text("abcde", 0, 0, false, false), new Text("fghij", 0, 9, false, false)), 18),
                layout("abcdefghij", 30));
    }

    @Test
    void boldGlyphsAreWiderSoBoldTextBreaksSooner() {
        assertEquals(1, lineCount(layout("aaaaa aaaaa", 66)));
        assertEquals(
                new MarkupLayout(
                        List.of(new Text("aaaaa", 0, 0, true, false), new Text("aaaaa", 0, 9, false, false)), 18),
                layout("**aaaaa** aaaaa", 66));
    }

    @Test
    void eachStyleChangeStartsAPiece() {
        assertEquals(
                List.of(
                        new Text("a ", 0, 0, false, false),
                        new Text("b", 10, 0, false, true),
                        new Text(" c", 16, 0, false, false)),
                layout("a *b* c", 100).pieces());
    }

    @Test
    void lineBreakStartsALine() {
        assertEquals(
                new MarkupLayout(List.of(new Text("a", 0, 0, false, false), new Text("b", 0, 9, false, false)), 18),
                layout("a\nb", 100));
    }

    @Test
    void eachBlockBreaksOnlyItsOwnText() {
        assertEquals(
                new MarkupLayout(
                        List.of(
                                new Text("aaa", 0, 0, false, false),
                                new Text("bb", 0, 9, false, false),
                                new Text("c", 0, 27, false, false)),
                        36),
                layout("aaa bb\n\nc", 30));
    }

    @Test
    void blocksAreABlankLineApartExceptListItemsThatFollowEachOther() {
        assertEquals(
                new MarkupLayout(
                        List.of(
                                new Text("a", 0, 0, false, false),
                                new Text("• ", 0, 18, false, false),
                                new Text("b", 10, 18, false, false),
                                new Text("• ", 0, 27, false, false),
                                new Text("c", 10, 27, false, false),
                                new Text("d", 0, 45, false, false)),
                        54),
                layout("a\n- b\n- c\n\nd", 100));
    }

    @Test
    void wrappedListItemLinesStartAfterTheMarker() {
        assertEquals(
                List.of(
                        new Text("12. ", 0, 0, false, false),
                        new Text("aaa", 22, 0, false, false),
                        new Text("bbb", 22, 9, false, false)),
                layout("12. aaa bbb", 60).pieces());
    }

    @Test
    void emptyListItemHasItsMarkerOnOneLine() {
        assertEquals(new MarkupLayout(List.of(new Text("• ", 0, 0, false, false)), 9), layout("- ", 100));
    }

    @Test
    void itemChipMakesItsLineTallerAndTextIsCenteredOnIt() {
        assertEquals(
                new MarkupLayout(
                        List.of(
                                new Text("a ", 0, 3, false, false),
                                new Item(STONE, 10, 0),
                                new Text(" b", 26, 3, false, false)),
                        16),
                layout("a <item:minecraft:stone> b", 100));
    }

    @Test
    void itemChipNeverBreaks() {
        assertEquals(
                new MarkupLayout(List.of(new Text("aaaa", 0, 0, false, false), new Item(STONE, 0, 9)), 25),
                layout("aaaa<item:minecraft:stone>", 30));
    }

    @Test
    void questLinkShowsTheTitleAndWrapsLikeText() {
        assertEquals(
                List.of(
                        new QuestLink(IRON_QUEST, "Get", 0, 0, true, false),
                        new QuestLink(IRON_QUEST, "iron", 0, 9, true, false)),
                layout("**<quest:examplepack:iron>**", 30).pieces());
    }

    @Test
    void linkToAHiddenQuestIsPlainTextUntilTheCacheIsClearedOnReveal() {
        var cache = new MarkupLayoutCache(sources);

        assertEquals(
                List.of(new Text("Secret", 0, 0, true, false)),
                cache.layout("**<quest:examplepack:secret>**", 100).pieces());

        hidden.remove(SECRET_QUEST);
        cache.clear();
        assertEquals(
                List.of(new QuestLink(SECRET_QUEST, "Secret", 0, 0, true, false)),
                cache.layout("**<quest:examplepack:secret>**", 100).pieces());
    }

    @Test
    void linkToAQuestTheBookDoesNotHaveIsTheTagAsText() {
        assertEquals(
                List.of(new Text("<quest:examplepack:gold>", 0, 0, false, true)),
                layout("*<quest:examplepack:gold>*", 200).pieces());
    }

    @Test
    void keyShowsItsBindingOrTheTagIfTheKeyIsUnknown() {
        assertEquals(
                List.of(new Text("Press Space or <key:key.fly>", 0, 0, false, false)),
                layout("Press <key:key.jump> or <key:key.fly>", 400).pieces());
    }

    @Test
    void imageKeepsItsWidthUpToTheLine() {
        assertEquals(
                new MarkupLayout(List.of(new Image(MAP, 0, 0, 40, 20)), 20),
                layout("<image:examplepack:map.png width=40>", 100));
        assertEquals(
                new MarkupLayout(List.of(new Image(MAP, 0, 0, 100, 50)), 50),
                layout("<image:examplepack:map.png width=400>", 100));
    }

    @Test
    void cacheReturnsTheSameLayoutForTheSameTextAndWidth() {
        var cache = new MarkupLayoutCache(sources);
        MarkupLayout first = cache.layout("hello world", 40);

        assertSame(first, cache.layout("hello world", 40));
        assertNotEquals(first, cache.layout("hello world", 100));
        assertNotEquals(first, cache.layout("hello there", 40));
    }

    @Test
    void cacheKeepsLayoutsUntilCleared() {
        var cache = new MarkupLayoutCache(sources);
        MarkupLayout before = cache.layout("<quest:examplepack:iron>", 100);
        titles.put(IRON_QUEST, "Mine iron");

        assertSame(before, cache.layout("<quest:examplepack:iron>", 100));

        cache.clear();
        MarkupLayout after = cache.layout("<quest:examplepack:iron>", 100);
        assertNotSame(before, after);
        assertEquals(List.of(new QuestLink(IRON_QUEST, "Mine iron", 0, 0, false, false)), after.pieces());
    }

    private static long lineCount(MarkupLayout layout) {
        return layout.pieces().stream()
                .mapToInt(MarkupLayout.Piece::y)
                .distinct()
                .count();
    }
}
