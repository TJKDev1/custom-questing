package io.github.tjkdev1.customquesting.client.book;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.Codec;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.client.render.CanvasScreen;
import io.github.tjkdev1.customquesting.client.render.FontGlyphAdvances;
import io.github.tjkdev1.customquesting.client.render.QuestCanvas;
import io.github.tjkdev1.customquesting.client.sync.SyncedBook;
import io.github.tjkdev1.customquesting.client.sync.SyncedProgress;
import io.github.tjkdev1.customquesting.client.theme.Theme;
import io.github.tjkdev1.customquesting.client.theme.ThemeLoader;
import io.github.tjkdev1.customquesting.client.ui.MarkupLayoutCache;
import io.github.tjkdev1.customquesting.client.ui.ScrollList;
import io.github.tjkdev1.customquesting.client.ui.UiSound;
import io.github.tjkdev1.customquesting.network.ChapterManifest;
import io.github.tjkdev1.customquesting.platform.client.ClientPlatform;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Quest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

// The chapter list on the left and the selected chapter's map on the right. See docs/DESIGN.md#screen.
public final class QuestBookScreen extends CanvasScreen {
    // Vanilla 1.21.1 binds no key to K.
    public static final KeyMapping KEY =
            new KeyMapping("customquesting.config.key.open_book", InputConstants.KEY_K, "customquesting.config.keys");
    private static final int MARGIN = 8;
    private static final int GAP = 4;
    private static final int LIST_WIDTH = 140;
    private static final int ROW_HEIGHT = 20;
    private static final int ICON_SIZE = 16;
    private static final int PADDING = 6;
    // Centres a line of vanilla's 8-pixel-tall glyphs in a row.
    private static final int TEXT_OFFSET = (ROW_HEIGHT - 8) / 2;
    private static final int TEXT_COLOR = 0xFFE0E0E0;
    private static final int MUTED_TEXT_COLOR = 0xFF9098A0;
    private static final int SELECTED_COLOR = 0x30FFFFFF;
    private static final int HOVER_COLOR = 0x18FFFFFF;
    private static final float CLICK_VOLUME = 0.25F;

    private record Row(@Nullable ResourceLocation chapter, String title, ItemStack icon) {}

    private final Theme theme;
    private final ScrollList list;
    private SyncedBook book;
    private Codec<Quest> questCodec;
    private List<Row> rows = List.of();
    private @Nullable ResourceLocation selected;
    private String selectedTitle = "";
    // The selected chapter's map. Null while the server sends the chapter.
    private @Nullable QuestMap map;
    private @Nullable ChapterMap chapterMap;
    private final BookMarkupSources sources;
    // One per screen. A key is rebound in another screen, and the book makes a new screen each time it opens.
    private final MarkupLayoutCache layouts;
    private final QuestPanel panel;
    private String loadingText = "";
    private String emptyText = "";
    private int listRight;
    private int mapLeft;
    private int hoveredRow = -1;

    // clickSound plays when a chapter row is clicked.
    QuestBookScreen(SyncedBook book, Theme theme, Runnable clickSound, BookMarkupSources sources) {
        super(Component.translatable("customquesting.screen.book.title"), theme.font());
        this.theme = theme;
        this.sources = sources;
        layouts = new MarkupLayoutCache(sources);
        panel = new QuestPanel(theme, sources, layouts, this::closeQuest, this::selectQuest);
        list = new ScrollList(ROW_HEIGHT, this::renderRow, clickSound);
        this.book = book;
        this.questCodec = codec(book);
        show(book);
    }

    // Each way to open the book works only while the book file allows it.
    public static void register(ClientPlatform platform) {
        platform.registerKey(KEY, () -> open(Book::keybind));
        platform.registerScreenWidget(InventoryBookButton::of);
        platform.registerItemUse(stack -> isBookItem(stack) && open(Book::bookItem));
    }

    static boolean allows(@Nullable SyncedBook book, Predicate<Book> way) {
        return book != null && way.test(book.manifest().book());
    }

    static boolean isBookItem(ItemStack stack) {
        return CustomQuesting.BOOK_ITEM.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    static boolean open(Predicate<Book> way) {
        SyncedBook synced = SyncedBook.current().orElse(null);
        if (synced == null || !allows(synced, way)) {
            return false;
        }
        ResourceLocation id = synced.manifest().book().theme();
        Theme theme = ThemeLoader.INSTANCE.find(id == null ? ThemeLoader.DEFAULT : id);
        Minecraft minecraft = Minecraft.getInstance();
        Style style = Style.EMPTY.withFont(theme.font());
        var sources = new BookMarkupSources(
                new FontGlyphAdvances(minecraft.font.getSplitter(), style),
                new FontGlyphAdvances(minecraft.font.getSplitter(), style.withBold(true)),
                BookMarkupSources::boundKey,
                I18n.get("customquesting.screen.quest.other_quest"));
        minecraft.setScreen(new QuestBookScreen(
                synced, theme, () -> UiSound.play(theme.sounds().click(), CLICK_VOLUME), sources));
        return true;
    }

    private static Codec<Quest> codec(SyncedBook book) {
        return Quest.codec(
                CustomQuesting.taskTypes(),
                CustomQuesting.rewardTypes(),
                book.manifest().book().experimental());
    }

    private void show(SyncedBook shown) {
        book = shown;
        questCodec = codec(shown);
        rows = rows(shown.manifest());
        list.setRowCount(rows.size());
        Optional<Row> kept = rows.stream()
                .filter(row -> row.chapter() != null && Objects.equals(row.chapter(), selected))
                .findFirst();
        Optional<Row> first = rows.stream().filter(row -> row.chapter() != null).findFirst();
        kept.or(() -> first).ifPresentOrElse(this::select, () -> {
            selected = null;
            selectedTitle = "";
            showMap(null);
        });
    }

    // Chapters without a group first, then each group in the book's order under a header. A chapter naming a group
    // the book doesn't list has no group. A group id the book lists twice is shown once, at its first entry, as the web
    // editor shows it.
    private static List<Row> rows(ChapterManifest manifest) {
        Map<String, List<ChapterManifest.Entry>> grouped = new LinkedHashMap<>();
        grouped.put("", new ArrayList<>());
        for (Book.ChapterGroup group : manifest.book().chapterGroups()) {
            grouped.put(group.id(), new ArrayList<>());
        }
        for (ChapterManifest.Entry chapter : manifest.chapters()) {
            String group = chapter.group() != null && grouped.containsKey(chapter.group()) ? chapter.group() : "";
            Objects.requireNonNull(grouped.get(group)).add(chapter);
        }
        List<Row> rows = new ArrayList<>();
        addChapters(rows, Objects.requireNonNull(grouped.get("")));
        for (Book.ChapterGroup group : manifest.book().chapterGroups()) {
            List<ChapterManifest.Entry> chapters = grouped.remove(group.id());
            if (chapters != null && !chapters.isEmpty()) {
                rows.add(new Row(null, group.title().toComponent().getString(), icon(group.icon())));
                addChapters(rows, chapters);
            }
        }
        return List.copyOf(rows);
    }

    private static void addChapters(List<Row> rows, List<ChapterManifest.Entry> chapters) {
        for (ChapterManifest.Entry chapter : chapters) {
            rows.add(new Row(chapter.id(), chapter.title().toComponent().getString(), icon(chapter.icon())));
        }
    }

    private static ItemStack icon(@Nullable ResourceLocation item) {
        return item == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(item));
    }

    private void select(Row row) {
        ResourceLocation chapter = Objects.requireNonNull(row.chapter());
        selected = chapter;
        selectedTitle = row.title();
        openMap(chapter);
    }

    private void openMap(ResourceLocation chapter) {
        showMap(book.open(chapter)
                .map(quests -> ChapterMap.decode(
                        chapter, quests, questCodec, book.manifest().problems()))
                .orElse(null));
    }

    // Quest text links to quests of the chapter shown, so its layouts are made again for each chapter.
    private void showMap(@Nullable ChapterMap shown) {
        chapterMap = shown;
        map = shown == null ? null : new QuestMap(Objects.requireNonNull(selected), shown, theme);
        sources.show(shown);
        layouts.clear();
        setMapBounds();
    }

    // Below the chapter title, inside the panel's border. The quest panel covers the map's right side.
    private void setMapBounds() {
        int border = theme.panel().border();
        int mapTop = MARGIN + ROW_HEIGHT + PADDING;
        int mapRight = width - MARGIN - border;
        if (map != null) {
            map.setBounds(mapLeft + border, mapTop, mapRight, height - MARGIN - border);
        }
        panel.setBounds(
                Math.max(mapLeft + border, mapRight - QuestPanel.WIDTH), mapTop, mapRight, height - MARGIN - border);
    }

    // The quest the map has selected, if it's one the panel can show. An error node has no quest.
    private @Nullable Quest selectedQuest() {
        if (map == null || chapterMap == null) {
            return null;
        }
        ResourceLocation id = map.selected().orElse(null);
        return id == null ? null : chapterMap.quests[chapterMap.indexOf(id)];
    }

    private void closeQuest() {
        if (map != null) {
            map.deselect();
        }
    }

    private void selectQuest(ResourceLocation quest) {
        if (map != null) {
            map.select(quest);
        }
    }

    @Override
    protected void init() {
        panel.setCloseText(I18n.get("customquesting.screen.quest.close"));
        loadingText = I18n.get("customquesting.screen.book.loading");
        emptyText = I18n.get("customquesting.screen.book.no_chapters");
        listRight = MARGIN + LIST_WIDTH;
        mapLeft = listRight + GAP;
        int border = theme.panel().border();
        list.setBounds(MARGIN + border, MARGIN + border, listRight - border, height - MARGIN - border);
        setMapBounds();
    }

    // Not @HotPath: it runs only while the book screen is open, and its allocations are the Optionals that
    // SyncedBook.current() and SyncedProgress.current() return.
    @Override
    public void tick() {
        SyncedBook current = SyncedBook.current().orElse(null);
        if (current == null) {
            onClose();
        } else {
            follow(current);
        }
        SyncedProgress progress = SyncedProgress.current().orElse(null);
        if (progress != null) {
            follow(progress);
        }
    }

    // The server sends progress for the chapter the client says it has open.
    void follow(SyncedProgress progress) {
        if (selected != null) {
            progress.open(selected);
        }
        if (map != null) {
            map.update(progress);
        }
    }

    @Override
    public void removed() {
        SyncedProgress.current().ifPresent(SyncedProgress::close);
    }

    // A reload sends a new manifest while the screen is open, and a requested chapter arrives between ticks.
    void follow(SyncedBook current) {
        if (current != book) {
            show(current);
        } else if (selected != null && map == null && !book.isRequested(selected)) {
            openMap(selected);
        }
    }

    @Override
    protected void render(QuestCanvas canvas, int mouseX, int mouseY) {
        hoveredRow = list.rowAt(mouseX, mouseY);
        theme.panel().draw(canvas, MARGIN, MARGIN, listRight, height - MARGIN);
        list.render(canvas);
        theme.panel().draw(canvas, mapLeft, MARGIN, width - MARGIN, height - MARGIN);
        int textLeft = mapLeft + PADDING;
        if (selected == null) {
            canvas.text(emptyText, textLeft, MARGIN + PADDING, MUTED_TEXT_COLOR);
            return;
        }
        canvas.text(selectedTitle, textLeft, MARGIN + PADDING, TEXT_COLOR);
        if (map == null) {
            canvas.text(loadingText, textLeft, MARGIN + PADDING + ROW_HEIGHT, MUTED_TEXT_COLOR);
            return;
        }
        Quest quest = selectedQuest();
        if (quest == null) {
            map.render(canvas, mouseX, mouseY);
            return;
        }
        boolean overPanel = panel.isInside(mouseX, mouseY);
        map.render(canvas, overPanel ? Integer.MIN_VALUE : mouseX, overPanel ? Integer.MIN_VALUE : mouseY);
        panel.show(map.selected().orElseThrow(), quest);
        panel.render(canvas, mouseX, mouseY);
    }

    private void renderRow(QuestCanvas canvas, int index, int left, int top, int right) {
        Row row = rows.get(index);
        ResourceLocation chapter = row.chapter();
        if (chapter != null && chapter.equals(selected)) {
            canvas.fill(left, top, right, top + ROW_HEIGHT, SELECTED_COLOR);
        } else if (chapter != null && index == hoveredRow) {
            canvas.fill(left, top, right, top + ROW_HEIGHT, HOVER_COLOR);
        }
        int textLeft = left + PADDING;
        if (!row.icon().isEmpty()) {
            canvas.item(row.icon(), textLeft, top + (ROW_HEIGHT - ICON_SIZE) / 2);
            textLeft += ICON_SIZE + GAP;
        }
        canvas.text(row.title(), textLeft, top + TEXT_OFFSET, chapter == null ? MUTED_TEXT_COLOR : TEXT_COLOR);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int index = list.rowAt(mouseX, mouseY);
        // A group title isn't a button, so it neither clicks nor selects.
        if (index >= 0 && rows.get(index).chapter() == null) {
            return super.mouseClicked(mouseX, mouseY, button);
        }
        if (list.mouseClicked(mouseX, mouseY)) {
            if (index >= 0) {
                select(rows.get(index));
            }
            return true;
        }
        if (button == 0 && selectedQuest() != null && panel.mouseClicked(mouseX, mouseY)) {
            return true;
        }
        if (button == 0 && map != null && map.mouseClicked(mouseX, mouseY)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return list.mouseScrolled(mouseX, mouseY, scrollY)
                || (selectedQuest() != null && panel.mouseScrolled(mouseX, mouseY, scrollY))
                || (map != null && map.mouseScrolled(mouseX, mouseY, scrollY))
                || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return list.mouseDragged(mouseY)
                || panel.mouseDragged(mouseY)
                || (map != null && map.mouseDragged(dragX, dragY))
                || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean panned = map != null && map.mouseReleased();
        boolean scrolled = panel.mouseReleased();
        return list.mouseReleased() || panned || scrolled || super.mouseReleased(mouseX, mouseY, button);
    }
}
