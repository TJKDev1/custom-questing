package io.github.tjkdev1.customquesting.client.book;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tjkdev1.customquesting.client.render.RecordingCanvas;
import io.github.tjkdev1.customquesting.client.theme.Theme;
import io.github.tjkdev1.customquesting.client.ui.MarkupLayoutCache;
import io.github.tjkdev1.customquesting.quest.Dependencies;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestText;
import io.github.tjkdev1.customquesting.quest.Visibility;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

// The panel spans x 0 to 180 and y 0 to 200 with a 1-pixel border. Glyphs are 6 pixels wide, 7 in bold. The header
// starts at (7, 7), and the description from (7, 35) to (171, 193). The 30-pixel "Close" starts at x 143.
class QuestPanelTest {
    private static final ResourceLocation PANEL = ResourceLocation.fromNamespaceAndPath("customquesting", "panel");
    private static final ResourceLocation SOUND = ResourceLocation.fromNamespaceAndPath("customquesting", "sound");
    private static final Theme THEME = new Theme(
            new Theme.Panel(PANEL, 1),
            Map.of(),
            Style.DEFAULT_FONT,
            new Theme.Sounds(SOUND, SOUND, SOUND),
            new Theme.Lines(0xFF4B5563, 0xFFD6DBE3));
    private static final ResourceLocation CHAPTER = ResourceLocation.fromNamespaceAndPath("examplepack", "ch");
    private static final ResourceLocation IRON = ResourceLocation.fromNamespaceAndPath("examplepack", "ch/iron");
    private static final int TEXT = 0xFFE0E0E0;
    private static final int MUTED = 0xFF9098A0;

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final BookMarkupSources sources = sources();
    private final List<ResourceLocation> selected = new ArrayList<>();
    private boolean closed;
    private final QuestPanel panel = panel();

    static BookMarkupSources sources() {
        return new BookMarkupSources(codePoint -> 6, codePoint -> 7, key -> Optional.empty(), "another quest");
    }

    private QuestPanel panel() {
        QuestPanel shown =
                new QuestPanel(THEME, sources, new MarkupLayoutCache(sources), () -> closed = true, selected::add);
        shown.setCloseText("Close");
        shown.setBounds(0, 0, 180, 200);
        return shown;
    }

    private static Quest quest(String title, @Nullable String subtitle, @Nullable String icon, String description) {
        return new Quest(
                new QuestText.Literal(title),
                subtitle == null ? null : new QuestText.Literal(subtitle),
                icon == null ? null : ResourceLocation.parse(icon),
                Quest.Position.ORIGIN,
                null,
                1,
                new Dependencies.All(List.of()),
                Visibility.VISIBLE,
                new QuestText.Literal(description),
                Quest.TasksRequired.ALL,
                List.of(),
                List.of(),
                false,
                null,
                List.of(),
                null);
    }

    private void show(Quest quest) {
        sources.show(ChapterMap.of(CHAPTER, Map.of(IRON, quest("Get iron", null, null, "")), List.of()));
        panel.show(IRON, quest);
    }

    private RecordingCanvas render(int mouseX, int mouseY) {
        var canvas = new RecordingCanvas();
        panel.render(canvas, mouseX, mouseY);
        return canvas;
    }

    private static <T> List<T> calls(RecordingCanvas canvas, Class<T> type) {
        return canvas.calls().stream().filter(type::isInstance).map(type::cast).toList();
    }

    @Test
    void headerShowsIconTitleSubtitleAndClose() {
        show(quest("Iron", "Mine it", "minecraft:iron_ingot", ""));

        RecordingCanvas canvas = render(-1, -1);

        assertEquals(
                List.of(
                        new RecordingCanvas.Text("Iron", 27, 7, TEXT),
                        new RecordingCanvas.Text("Mine it", 27, 19, MUTED),
                        new RecordingCanvas.Text("Close", 143, 7, MUTED)),
                canvas.texts());
        RecordingCanvas.Item icon = calls(canvas, RecordingCanvas.Item.class).getFirst();
        assertEquals("minecraft:iron_ingot", icon.stack().getItem().toString());
        assertEquals(List.of(7, 7), List.of(icon.x(), icon.y()));
        assertTrue(canvas.calls().contains(new RecordingCanvas.PushScissor(27, 7, 139, 31)));
    }

    @Test
    void titleWithoutIconStartsAtTheEdgeAndNoSubtitleIsDrawn() {
        show(quest("Iron", null, null, ""));

        assertEquals(
                List.of(new RecordingCanvas.Text("Iron", 7, 7, TEXT), new RecordingCanvas.Text("Close", 143, 7, MUTED)),
                render(-1, -1).texts());
    }

    @Test
    void longDescriptionScrollsWithTheWheel() {
        String lines = IntStream.range(0, 40).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));
        show(quest("Iron", null, null, lines));
        render(-1, -1);

        assertTrue(panel.mouseScrolled(50, 100, -1));

        // Three 12-pixel steps: line 0 moves from y 35 to y -1, outside the scissor that clips the description.
        List<RecordingCanvas.Text> texts = render(-1, -1).texts();
        assertEquals(new RecordingCanvas.Text("line 0", 7, -1, TEXT), texts.get(2));
        // The scrollbar's track and thumb.
        assertEquals(2, calls(render(-1, -1), RecordingCanvas.Fill.class).size());
    }

    @Test
    void showingAnotherQuestScrollsBackToTheTop() {
        String lines = IntStream.range(0, 40).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));
        show(quest("Iron", null, null, lines));
        render(-1, -1);
        panel.mouseScrolled(50, 100, -1);

        show(quest("Gold", null, null, lines));

        assertEquals(
                new RecordingCanvas.Text("line 0", 7, 35, TEXT),
                render(-1, -1).texts().get(2));
    }

    @Test
    void closeButtonClosesThePanel() {
        show(quest("Iron", null, null, ""));
        render(-1, -1);

        assertTrue(panel.mouseClicked(150, 10));

        assertTrue(closed);
    }

    @Test
    void everyClickInsideIsThePanelsAndNoneOutside() {
        show(quest("Iron", null, null, ""));
        render(-1, -1);

        assertTrue(panel.mouseClicked(90, 150));
        assertFalse(panel.mouseClicked(180, 150));
        assertFalse(panel.mouseScrolled(180, 150, 1));
        assertFalse(closed);
    }

    @Test
    void linkToAQuestInTheChapterIsUnderlinedAndSelectsIt() {
        show(quest("Iron", null, null, "See <quest:examplepack:ch/iron>"));

        RecordingCanvas canvas = render(-1, -1);
        assertTrue(canvas.texts().contains(new RecordingCanvas.Text("Get iron", 31, 35, TEXT)));
        assertTrue(canvas.calls().contains(new RecordingCanvas.Fill(31, 43, 79, 44, TEXT)));

        panel.mouseClicked(40, 38);

        assertEquals(List.of(IRON), selected);
    }

    @Test
    void linkToAQuestTheClientDoesNotHaveShowsPlainTextThatSelectsNothing() {
        show(quest("Iron", null, null, "<quest:examplepack:secret/boss>"));

        RecordingCanvas canvas = render(-1, -1);
        panel.mouseClicked(10, 38);

        assertTrue(canvas.texts().contains(new RecordingCanvas.Text("another quest", 7, 35, TEXT)));
        assertTrue(calls(canvas, RecordingCanvas.Fill.class).isEmpty());
        assertEquals(List.of(), selected);
    }

    @Test
    void hoveredItemChipShowsTheSameStackEveryFrameAfterTheScissor() {
        show(quest("Iron", null, null, "<item:minecraft:stone>"));

        RecordingCanvas first = render(10, 40);
        RecordingCanvas second = render(10, 40);

        RecordingCanvas.ItemTooltip tooltip =
                (RecordingCanvas.ItemTooltip) second.calls().getLast();
        assertSame(calls(first, RecordingCanvas.ItemTooltip.class).getFirst().stack(), tooltip.stack());
        assertSame(calls(second, RecordingCanvas.Item.class).getFirst().stack(), tooltip.stack());
        assertEquals(List.of(10, 40), List.of(tooltip.mouseX(), tooltip.mouseY()));
    }

    @Test
    void itemChipScrolledUnderTheHeaderShowsNoTooltip() {
        String lines = IntStream.range(0, 40).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));
        show(quest("Iron", null, null, "<item:minecraft:stone>\n" + lines));
        render(-1, -1);
        panel.mouseScrolled(50, 100, -1);

        // The chip now spans y -1 to 15, under the header.
        RecordingCanvas canvas = render(10, 10);

        assertEquals(-1, calls(canvas, RecordingCanvas.Item.class).getFirst().y());
        assertTrue(calls(canvas, RecordingCanvas.ItemTooltip.class).isEmpty());
    }

    @Test
    void hoveredIconShowsItsTooltip() {
        show(quest("Iron", null, "minecraft:iron_ingot", ""));

        RecordingCanvas canvas = render(10, 10);

        RecordingCanvas.ItemTooltip tooltip =
                (RecordingCanvas.ItemTooltip) canvas.calls().getLast();
        assertSame(calls(canvas, RecordingCanvas.Item.class).getFirst().stack(), tooltip.stack());
    }

    @Test
    void frameIsThePanelThenTheHeaderThenTheClippedDescription() {
        show(quest("Iron", "Mine it", "minecraft:iron_ingot", "Hi"));

        List<RecordingCanvas.Call> calls = render(-1, -1).calls();

        RecordingCanvas.Item icon = (RecordingCanvas.Item) calls.get(1);
        assertEquals(
                List.of(
                        new RecordingCanvas.NineSlice(PANEL, 0, 0, 180, 200, 1),
                        icon,
                        new RecordingCanvas.PushScissor(27, 7, 139, 31),
                        new RecordingCanvas.Text("Iron", 27, 7, TEXT),
                        new RecordingCanvas.Text("Mine it", 27, 19, MUTED),
                        new RecordingCanvas.PopScissor(),
                        new RecordingCanvas.Text("Close", 143, 7, MUTED),
                        new RecordingCanvas.PushScissor(7, 35, 171, 193),
                        new RecordingCanvas.Text("Hi", 7, 35, TEXT),
                        new RecordingCanvas.PopScissor()),
                calls);
    }

    @Test
    void panelOwnsExactlyItsBounds() {
        show(quest("Iron", null, null, ""));
        render(-1, -1);

        assertTrue(panel.isInside(0, 0));
        assertTrue(panel.isInside(179.9, 199.9));
        assertFalse(panel.isInside(-0.1, 100));
        assertFalse(panel.isInside(180, 100));
        assertFalse(panel.isInside(100, -0.1));
        assertFalse(panel.isInside(100, 200));
    }

    @Test
    void closeButtonCoversOnlyItsText() {
        show(quest("Iron", null, null, ""));
        render(-1, -1);

        panel.mouseClicked(142.9, 10);
        panel.mouseClicked(173, 10);
        panel.mouseClicked(150, 6.9);
        panel.mouseClicked(150, 19);
        assertFalse(closed);

        panel.mouseClicked(143, 7);
        assertTrue(closed);
    }

    @Test
    void scrollbarDragsTheDescription() {
        String lines = IntStream.range(0, 40).mapToObj(i -> "line " + i).collect(Collectors.joining("\n"));
        show(quest("Iron", null, null, lines));
        render(-1, -1);

        // The track runs from y 35 to 199 at x 175; the thumb starts at its top.
        assertTrue(panel.mouseClicked(176, 36));
        assertTrue(panel.mouseDragged(76));
        assertTrue(panel.mouseReleased());
        assertFalse(panel.mouseDragged(100));
        assertFalse(panel.mouseReleased());

        assertTrue(render(-1, -1).texts().get(2).y() < 35);
        assertEquals(List.of(), selected);
    }

    @Test
    void linkEndsWhereItsTextEnds() {
        show(quest("Iron", null, null, "See <quest:examplepack:ch/iron>"));
        render(-1, -1);

        panel.mouseClicked(79, 38);
        panel.mouseClicked(40, 44);
        panel.mouseClicked(30.9, 38);
        assertEquals(List.of(), selected);

        panel.mouseClicked(78.9, 43.9);
        assertEquals(List.of(IRON), selected);
    }

    @Test
    void itemChipTooltipCoversOnlyTheChip() {
        show(quest("Iron", null, null, "<item:minecraft:stone>"));

        assertTrue(calls(render(23, 40), RecordingCanvas.ItemTooltip.class).isEmpty());
        assertTrue(calls(render(10, 51), RecordingCanvas.ItemTooltip.class).isEmpty());
        assertEquals(1, calls(render(22, 50), RecordingCanvas.ItemTooltip.class).size());
        assertEquals(1, calls(render(7, 35), RecordingCanvas.ItemTooltip.class).size());
    }

    @Test
    void anotherQuestReplacesTheChipsOfTheLast() {
        show(quest("Iron", null, null, "<item:minecraft:stone>"));
        render(-1, -1);

        show(quest("Gold", null, null, "Just text"));

        RecordingCanvas canvas = render(10, 40);
        assertTrue(calls(canvas, RecordingCanvas.Item.class).isEmpty());
        assertTrue(calls(canvas, RecordingCanvas.ItemTooltip.class).isEmpty());
    }

    @Test
    void keyTagShowsTheCurrentBinding() {
        var bound = new BookMarkupSources(
                codePoint -> 6,
                codePoint -> 7,
                key -> key.equals("key.jump") ? Optional.of("Space") : Optional.empty(),
                "another quest");
        var shown = new QuestPanel(THEME, bound, new MarkupLayoutCache(bound), () -> {}, selected::add);
        shown.setBounds(0, 0, 180, 200);
        shown.show(IRON, quest("Iron", null, null, "Press <key:key.jump>"));

        var canvas = new RecordingCanvas();
        shown.render(canvas, -1, -1);

        assertTrue(canvas.texts().contains(new RecordingCanvas.Text("Press Space", 7, 35, TEXT)));
    }

    @Test
    void withNoChapterShownEveryLinkIsThePlaceholder() {
        panel.show(IRON, quest("Iron", null, null, "<quest:examplepack:ch/iron>"));

        assertTrue(render(-1, -1).texts().contains(new RecordingCanvas.Text("another quest", 7, 35, TEXT)));
    }
}
