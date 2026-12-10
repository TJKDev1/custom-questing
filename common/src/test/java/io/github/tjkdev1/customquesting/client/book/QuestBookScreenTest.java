package io.github.tjkdev1.customquesting.client.book;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tjkdev1.customquesting.client.render.RecordingCanvas;
import io.github.tjkdev1.customquesting.client.sync.ChapterCache;
import io.github.tjkdev1.customquesting.client.sync.SyncedBook;
import io.github.tjkdev1.customquesting.client.sync.SyncedProgress;
import io.github.tjkdev1.customquesting.client.theme.Theme;
import io.github.tjkdev1.customquesting.network.ChapterManifest;
import io.github.tjkdev1.customquesting.network.ChapterRequest;
import io.github.tjkdev1.customquesting.network.OpenChapter;
import io.github.tjkdev1.customquesting.network.PublicChapter;
import io.github.tjkdev1.customquesting.platform.client.ClientPlatform;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Claim;
import io.github.tjkdev1.customquesting.quest.QuestState;
import io.github.tjkdev1.customquesting.quest.QuestText;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

// The screen is 427 by 240. The chapter list's panel spans x 8 to 148 and its rows x 9 to 147, y 9 to 231: 11 rows
// of 20 pixels and part of a 12th. The map's panel starts at x 152, and its text at x 158.
class QuestBookScreenTest {
    private static final ResourceLocation PANEL = ResourceLocation.fromNamespaceAndPath("customquesting", "panel");
    private static final ResourceLocation SOUND = ResourceLocation.fromNamespaceAndPath("customquesting", "sound");
    private static final Theme THEME = new Theme(
            new Theme.Panel(PANEL, 1),
            Map.of(),
            Style.DEFAULT_FONT,
            new Theme.Sounds(SOUND, SOUND, SOUND),
            new Theme.Lines(0xFF4B5563, 0xFFD6DBE3));
    private static final String QUESTS = "{}";
    private static final int TEXT = 0xFFE0E0E0;
    private static final int MUTED = 0xFF9098A0;
    private static final String LOADING = "customquesting.screen.book.loading";

    // Chapter icons are items, which exist only once the registries are bootstrapped.
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @TempDir
    Path root;

    private final List<ChapterRequest> sent = new ArrayList<>();
    private int clicks;

    private static ResourceLocation chapter(String path) {
        return ResourceLocation.fromNamespaceAndPath("examplepack", path);
    }

    private static ChapterManifest.Entry entry(String path, @Nullable String group, @Nullable ResourceLocation icon) {
        return new ChapterManifest.Entry(
                chapter(path), new QuestText.Literal(path), icon, group, 0, PublicChapter.hash(QUESTS));
    }

    private static ChapterManifest manifest(List<Book.ChapterGroup> groups, List<ChapterManifest.Entry> chapters) {
        Book book = new Book(1, false, null, Claim.MANUAL, groups, true, true, false);
        return new ChapterManifest(book, chapters, List.of());
    }

    private static ChapterManifest numbered(int count) {
        return manifest(
                List.of(),
                IntStream.rangeClosed(1, count)
                        .mapToObj(number -> entry("chapter_" + number, null, null))
                        .toList());
    }

    private SyncedBook book(ChapterManifest manifest) {
        return new SyncedBook(manifest, new ChapterCache(root, "server example.org"), sent::add);
    }

    private SyncedBook cachedBook(ChapterManifest manifest) {
        new ChapterCache(root, "server example.org").write(PublicChapter.hash(QUESTS), QUESTS);
        return book(manifest);
    }

    private QuestBookScreen screen(SyncedBook book) {
        QuestBookScreen screen = new QuestBookScreen(book, THEME, () -> clicks++, QuestPanelTest.sources());
        screen.width = 427;
        screen.height = 240;
        screen.init();
        return screen;
    }

    private static RecordingCanvas render(QuestBookScreen screen, int mouseX, int mouseY) {
        RecordingCanvas canvas = new RecordingCanvas();
        screen.render(canvas, mouseX, mouseY);
        return canvas;
    }

    @Test
    void drawsOnlyTheVisibleChapterRows() {
        QuestBookScreen screen = screen(cachedBook(numbered(1000)));

        RecordingCanvas canvas = render(screen, 0, 0);

        List<RecordingCanvas.Text> expected = new ArrayList<>();
        for (int row = 0; row < 12; row++) {
            expected.add(new RecordingCanvas.Text("chapter_" + (row + 1), 15, 9 + row * 20 + 6, TEXT));
        }
        expected.add(new RecordingCanvas.Text("chapter_1", 158, 14, TEXT));
        assertEquals(expected, canvas.texts());
        assertEquals(
                new RecordingCanvas.NineSlice(PANEL, 8, 8, 140, 224, 1),
                canvas.calls().get(0));
        assertEquals(
                new RecordingCanvas.NineSlice(PANEL, 152, 8, 267, 224, 1),
                canvas.calls().get(19));
    }

    @Test
    void cachedChapterDrawsItsFirstFrameWithoutAskingTheServer() {
        QuestBookScreen screen = screen(cachedBook(numbered(3)));

        RecordingCanvas canvas = render(screen, 0, 0);

        assertEquals(List.of(), sent);
        assertEquals(
                new RecordingCanvas.Fill(9, 9, 147, 29, 0x30FFFFFF),
                canvas.calls().get(3));
        assertTrue(canvas.texts().stream().noneMatch(text -> text.text().equals(LOADING)));
        assertEquals(
                new RecordingCanvas.PushScissor(9, 9, 147, 231), canvas.calls().get(2));
    }

    @Test
    void uncachedChapterShowsLoadingUntilItArrives() {
        SyncedBook book = book(numbered(3));
        QuestBookScreen screen = screen(book);

        assertEquals(List.of(new ChapterRequest(chapter("chapter_1"))), sent);
        assertEquals(new RecordingCanvas.Text(LOADING, 158, 34, MUTED), last(render(screen, 0, 0)));

        screen.follow(book);
        assertEquals(new RecordingCanvas.Text(LOADING, 158, 34, MUTED), last(render(screen, 0, 0)));

        book.receive(new PublicChapter(chapter("chapter_1"), QUESTS));
        screen.follow(book);
        RecordingCanvas canvas = render(screen, 0, 0);
        assertEquals(
                new RecordingCanvas.Text("chapter_1", 158, 14, TEXT),
                canvas.texts().getLast());
        // The chapter has no quests, so its map draws nothing inside the area below the title.
        assertEquals(
                List.of(new RecordingCanvas.PushScissor(153, 34, 418, 231), new RecordingCanvas.PopScissor()),
                canvas.calls().subList(canvas.calls().size() - 2, canvas.calls().size()));
    }

    @Test
    void serverHearsWhichChapterIsSelected() {
        List<OpenChapter> opened = new ArrayList<>();
        SyncedProgress progress = new SyncedProgress(opened::add);
        QuestBookScreen screen = screen(cachedBook(numbered(3)));

        screen.follow(progress);
        screen.mouseClicked(50, 35, 0);
        screen.follow(progress);
        screen.follow(progress);

        assertEquals(List.of(new OpenChapter(chapter("chapter_1")), new OpenChapter(chapter("chapter_2"))), opened);
    }

    @Test
    void clickingAChapterSelectsItAndAsksForIt() {
        ChapterManifest.Entry uncached = new ChapterManifest.Entry(
                chapter("uncached"), new QuestText.Literal("uncached"), null, null, 0, PublicChapter.hash("[]"));
        QuestBookScreen screen =
                screen(cachedBook(manifest(List.of(), List.of(entry("chapter_1", null, null), uncached))));

        assertTrue(screen.mouseClicked(50, 35, 0));

        assertEquals(1, clicks);
        assertEquals(List.of(new ChapterRequest(chapter("uncached"))), sent);
        RecordingCanvas canvas = render(screen, 0, 0);
        assertEquals(
                new RecordingCanvas.Fill(9, 29, 147, 49, 0x30FFFFFF),
                canvas.calls().get(4));
        assertEquals(new RecordingCanvas.Text(LOADING, 158, 34, MUTED), last(canvas));
    }

    @Test
    void ungroupedChaptersComeFirstThenEachGroupUnderItsTitle() {
        List<Book.ChapterGroup> groups = List.of(
                new Book.ChapterGroup("basics", new QuestText.Literal("Basics"), null),
                new Book.ChapterGroup("empty", new QuestText.Literal("Empty"), null),
                new Book.ChapterGroup("beyond", new QuestText.Literal("Beyond"), null));
        QuestBookScreen screen = screen(cachedBook(manifest(
                groups,
                List.of(
                        entry("nether", "beyond", null),
                        entry("start", null, null),
                        entry("wood", "basics", null),
                        entry("lost", "missing", null),
                        entry("stone", "basics", null)))));

        RecordingCanvas canvas = render(screen, 0, 0);

        assertEquals(
                List.of("start", "lost", "Basics", "wood", "stone", "Beyond", "nether", "start"),
                canvas.texts().stream().map(RecordingCanvas.Text::text).toList());
        assertEquals(
                new RecordingCanvas.Text("Basics", 15, 55, MUTED),
                canvas.texts().get(2));
    }

    @Test
    void groupTheBookListsTwiceIsShownOnceAtItsFirstEntry() {
        List<Book.ChapterGroup> groups = List.of(
                new Book.ChapterGroup("basics", new QuestText.Literal("Basics"), null),
                new Book.ChapterGroup("beyond", new QuestText.Literal("Beyond"), null),
                new Book.ChapterGroup("basics", new QuestText.Literal("Basics again"), null));
        QuestBookScreen screen = screen(
                cachedBook(manifest(groups, List.of(entry("nether", "beyond", null), entry("wood", "basics", null)))));

        RecordingCanvas canvas = render(screen, 0, 0);

        assertEquals(
                List.of("Basics", "wood", "Beyond", "nether", "wood"),
                canvas.texts().stream().map(RecordingCanvas.Text::text).toList());
    }

    @Test
    void chapterIconDrawsBeforeItsTitle() {
        QuestBookScreen screen = screen(cachedBook(manifest(
                List.of(), List.of(entry("diamonds", null, ResourceLocation.withDefaultNamespace("diamond"))))));

        RecordingCanvas canvas = render(screen, 0, 0);

        RecordingCanvas.Item icon = (RecordingCanvas.Item) canvas.calls().get(4);
        assertEquals(Items.DIAMOND, icon.stack().getItem());
        assertEquals(15, icon.x());
        assertEquals(11, icon.y());
        assertEquals(
                new RecordingCanvas.Text("diamonds", 35, 15, TEXT),
                canvas.texts().get(0));
    }

    @Test
    void newManifestKeepsTheSelectedChapter() {
        QuestBookScreen screen = screen(cachedBook(numbered(3)));
        screen.mouseClicked(50, 55, 0);

        screen.follow(book(numbered(5)));

        assertEquals(
                new RecordingCanvas.Fill(9, 49, 147, 69, 0x30FFFFFF),
                render(screen, 0, 0).calls().get(5));
    }

    @Test
    void newManifestWithoutTheSelectedChapterSelectsTheFirst() {
        QuestBookScreen screen = screen(cachedBook(numbered(3)));
        screen.mouseClicked(50, 55, 0);

        screen.follow(book(numbered(2)));

        RecordingCanvas canvas = render(screen, 0, 0);
        assertEquals(
                List.of("chapter_1", "chapter_2", "chapter_1"),
                canvas.texts().stream().map(RecordingCanvas.Text::text).toList());
    }

    @Test
    void bookWhoseChaptersAreAllGroupedSelectsItsFirstChapter() {
        QuestBookScreen screen = screen(cachedBook(manifest(
                List.of(new Book.ChapterGroup("basics", new QuestText.Literal("Basics"), null)),
                List.of(entry("wood", "basics", null)))));

        assertEquals(
                new RecordingCanvas.Text("wood", 158, 14, TEXT),
                render(screen, 0, 0).texts().getLast());
    }

    @Test
    void clickingTheFirstRowSelectsIt() {
        QuestBookScreen screen = screen(cachedBook(numbered(3)));
        screen.mouseClicked(50, 35, 0);

        assertTrue(screen.mouseClicked(50, 9, 0));

        assertEquals(
                new RecordingCanvas.Text("chapter_1", 158, 14, TEXT),
                render(screen, 0, 0).texts().getLast());
    }

    @Test
    void clickingAGroupTitleOrBelowTheRowsIsNotHandled() {
        QuestBookScreen screen = screen(cachedBook(manifest(
                List.of(new Book.ChapterGroup("basics", new QuestText.Literal("Basics"), null)),
                List.of(entry("start", null, null), entry("wood", "basics", null)))));

        assertFalse(screen.mouseClicked(50, 35, 0));
        assertFalse(screen.mouseClicked(50, 100, 0));
        assertEquals(0, clicks);
        assertEquals(
                new RecordingCanvas.Text("start", 158, 14, TEXT),
                render(screen, 0, 0).texts().getLast());
    }

    @Test
    void wheelOverTheListScrollsIt() {
        QuestBookScreen screen = screen(cachedBook(numbered(100)));

        // Above the map, which zooms on the wheel.
        assertFalse(screen.mouseScrolled(300, 20, 0, -1));
        assertTrue(screen.mouseScrolled(50, 100, 0, -1));

        assertEquals(
                new RecordingCanvas.Text("chapter_4", 15, 15, TEXT),
                render(screen, 0, 0).texts().get(0));
    }

    @Test
    void scrollbarFollowsPressAndDragUntilRelease() {
        QuestBookScreen screen = screen(cachedBook(numbered(100)));

        assertTrue(screen.mouseClicked(145, 9, 0));
        assertTrue(screen.mouseDragged(145, 231, 0, 0, 222));
        assertTrue(screen.mouseReleased(145, 231, 0));

        assertFalse(screen.mouseDragged(145, 9, 0, 0, -222));
        assertFalse(screen.mouseReleased(145, 9, 0));
        assertEquals(
                new RecordingCanvas.Text("chapter_100", 15, 231 - 20 + 6, TEXT),
                render(screen, 0, 0).texts().get(11));
    }

    @Test
    void bookWithoutChaptersSaysSo() {
        QuestBookScreen screen = screen(book(numbered(0)));

        assertEquals(
                new RecordingCanvas.Text("customquesting.screen.book.no_chapters", 158, 14, MUTED),
                last(render(screen, 0, 0)));
        assertEquals(List.of(), sent);
    }

    @Test
    void hoveredChapterIsHighlighted() {
        QuestBookScreen screen = screen(cachedBook(numbered(3)));

        assertEquals(
                new RecordingCanvas.Fill(9, 29, 147, 49, 0x18FFFFFF),
                render(screen, 50, 35).calls().get(5));
    }

    @Test
    void eachWayOpensOnlyWhileTheBookFileAllowsIt() {
        SyncedBook keyOnly = book(settings(true, false, false));
        SyncedBook buttonAndItem = book(settings(false, true, true));

        assertTrue(QuestBookScreen.allows(keyOnly, Book::keybind));
        assertFalse(QuestBookScreen.allows(keyOnly, Book::inventoryButton));
        assertFalse(QuestBookScreen.allows(keyOnly, Book::bookItem));
        assertFalse(QuestBookScreen.allows(buttonAndItem, Book::keybind));
        assertTrue(QuestBookScreen.allows(buttonAndItem, Book::inventoryButton));
        assertTrue(QuestBookScreen.allows(buttonAndItem, Book::bookItem));
    }

    @Test
    void nothingOpensBeforeTheServerSendsABook() {
        assertFalse(QuestBookScreen.allows(null, book -> true));
    }

    @Test
    void otherItemsDoNotOpenTheBook() {
        assertFalse(QuestBookScreen.isBookItem(new ItemStack(Items.BOOK)));
        assertFalse(QuestBookScreen.isBookItem(ItemStack.EMPTY));
    }

    // SyncedBook.current() is empty in a unit test, so none of the three opens anything.
    @Test
    void registersTheKeyTheScreenWidgetAndTheItemUse() {
        var platform = new RecordingPlatform();

        QuestBookScreen.register(platform);

        assertEquals(List.of(QuestBookScreen.KEY), platform.keys);
        assertEquals(InputConstants.KEY_K, QuestBookScreen.KEY.getDefaultKey().getValue());
        assertEquals(1, platform.widgets.size());
        assertEquals(Optional.empty(), platform.widgets.get(0).apply(screen(book(numbered(1)))));
        assertEquals(1, platform.uses.size());
        assertFalse(platform.uses.get(0).test(new ItemStack(Items.BOOK)));
    }

    private static ChapterManifest settings(boolean keybind, boolean inventoryButton, boolean bookItem) {
        Book book = new Book(1, false, null, Claim.MANUAL, List.of(), keybind, inventoryButton, bookItem);
        return new ChapterManifest(book, List.of(), List.of());
    }

    private static final class RecordingPlatform implements ClientPlatform {
        private final List<KeyMapping> keys = new ArrayList<>();
        private final List<Function<Screen, Optional<? extends AbstractWidget>>> widgets = new ArrayList<>();
        private final List<Predicate<ItemStack>> uses = new ArrayList<>();

        @Override
        public void registerKey(KeyMapping key, Runnable onPress) {
            keys.add(key);
        }

        @Override
        public void registerScreenWidget(Function<Screen, Optional<? extends AbstractWidget>> widget) {
            widgets.add(widget);
        }

        @Override
        public void registerItemUse(Predicate<ItemStack> use) {
            uses.add(use);
        }
    }

    // Quest b's node is centred at (213, 132), left of the quest panel, which spans x 238 to 418 from y 34. Quest a
    // sits under the panel at x 357.
    private static final String TWO_QUESTS = "{\"examplepack:pair/a\": {\"title\": \"A\", \"position\": [0, 0]},"
            + " \"examplepack:pair/b\": {\"title\": \"B\", \"position\": [-6, 0],"
            + " \"description\": \"See <quest:examplepack:pair/a>\"}}";

    private QuestBookScreen screenWithTwoQuests() {
        var states = new EnumMap<QuestState, Theme.NodeStyle>(QuestState.class);
        for (QuestState state : QuestState.values()) {
            states.put(state, new Theme.NodeStyle(PANEL, PANEL, 0xFFFFFFFF));
        }
        Theme theme = new Theme(THEME.panel(), states, THEME.font(), THEME.sounds(), THEME.lines());
        ChapterManifest manifest = manifest(
                List.of(),
                List.of(new ChapterManifest.Entry(
                        chapter("pair"),
                        new QuestText.Literal("pair"),
                        null,
                        null,
                        0,
                        PublicChapter.hash(TWO_QUESTS))));
        new ChapterCache(root, "server example.org").write(PublicChapter.hash(TWO_QUESTS), TWO_QUESTS);
        QuestBookScreen screen = new QuestBookScreen(book(manifest), theme, () -> clicks++, QuestPanelTest.sources());
        screen.width = 427;
        screen.height = 240;
        screen.init();
        return screen;
    }

    private static boolean shows(RecordingCanvas canvas, String text) {
        return canvas.texts().stream().anyMatch(drawn -> drawn.text().equals(text));
    }

    @Test
    void clickingAQuestOpensItsPanelOverTheMap() {
        QuestBookScreen screen = screenWithTwoQuests();
        render(screen, 213, 132);

        assertTrue(screen.mouseClicked(213, 132, 0));
        screen.mouseReleased(213, 132, 0);

        RecordingCanvas canvas = render(screen, -1, -1);
        assertTrue(canvas.texts().contains(new RecordingCanvas.Text("B", 245, 41, TEXT)));
        assertTrue(canvas.calls().contains(new RecordingCanvas.NineSlice(PANEL, 238, 34, 180, 197, 1)));
    }

    @Test
    void linkInThePanelSelectsTheOtherQuestAndCloseShowsTheWholeMapAgain() {
        QuestBookScreen screen = screenWithTwoQuests();
        render(screen, 213, 132);
        screen.mouseClicked(213, 132, 0);
        screen.mouseReleased(213, 132, 0);
        render(screen, -1, -1);

        // "See " is 24 pixels, so the link starts at x 269 on the description's first line, y 69.
        assertTrue(screen.mouseClicked(272, 72, 0));
        assertTrue(shows(render(screen, -1, -1), "A"));

        // The close text is its translation key in tests, 198 pixels wide, ending at the panel's padding.
        assertTrue(screen.mouseClicked(240, 42, 0));
        RecordingCanvas closed = render(screen, -1, -1);
        assertFalse(shows(closed, "A"));
        assertFalse(closed.calls().contains(new RecordingCanvas.NineSlice(PANEL, 238, 34, 180, 197, 1)));
    }

    @Test
    void panelTakesTheWheelAndTheMapKeepsItsZoomBehindIt() {
        QuestBookScreen screen = screenWithTwoQuests();
        render(screen, 213, 132);
        screen.mouseClicked(213, 132, 0);
        screen.mouseReleased(213, 132, 0);
        List<RecordingCanvas.Sprite> before = sprites(render(screen, -1, -1));

        assertTrue(screen.mouseScrolled(300, 150, 0, 1));
        assertFalse(screen.mouseDragged(300, 150, 0, 0, 0));
        assertFalse(screen.mouseReleased(300, 150, 0));

        assertEquals(before, sprites(render(screen, -1, -1)));
    }

    private static List<RecordingCanvas.Sprite> sprites(RecordingCanvas canvas) {
        return canvas.calls().stream()
                .filter(RecordingCanvas.Sprite.class::isInstance)
                .map(RecordingCanvas.Sprite.class::cast)
                .toList();
    }

    private static RecordingCanvas.Call last(RecordingCanvas canvas) {
        return canvas.calls().get(canvas.calls().size() - 1);
    }
}
