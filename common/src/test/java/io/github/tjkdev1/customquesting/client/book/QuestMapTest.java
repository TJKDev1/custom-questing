package io.github.tjkdev1.customquesting.client.book;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tjkdev1.customquesting.client.render.RecordingCanvas;
import io.github.tjkdev1.customquesting.client.theme.Theme;
import io.github.tjkdev1.customquesting.network.ChapterManifest;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Dependencies;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestState;
import io.github.tjkdev1.customquesting.quest.QuestText;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.quest.Visibility;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

// The view is 768 pixels square from (0, 0). At zoom 1 a map unit is 24 pixels, and the view's centre, pixel 384,
// shows the middle of the chapter's positions.
class QuestMapTest {
    private static final int VIEW = 768;
    private static final ResourceLocation CHAPTER = ResourceLocation.fromNamespaceAndPath("examplepack", "big");
    private static final int LINE = 0xFF4B5563;
    private static final int HIGHLIGHT = 0xFFD6DBE3;
    private static final Theme THEME = theme();

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static int color(QuestState state) {
        return 0xFF000000 | (state.getSerializedName().hashCode() & 0xFFFFFF);
    }

    private static ResourceLocation sprite(String path) {
        return ResourceLocation.fromNamespaceAndPath("customquesting", path);
    }

    // Each state has its own shape, icon and color, named after it.
    private static Theme theme() {
        var states = new EnumMap<QuestState, Theme.NodeStyle>(QuestState.class);
        for (QuestState state : QuestState.values()) {
            String name = state.getSerializedName();
            states.put(
                    state,
                    new Theme.NodeStyle(sprite("theme/shape/" + name), sprite("theme/icon/" + name), color(state)));
        }
        ResourceLocation click = ResourceLocation.withDefaultNamespace("ui.button.click");
        return new Theme(
                new Theme.Panel(sprite("theme/panel"), 1),
                states,
                Style.DEFAULT_FONT,
                new Theme.Sounds(click, click, click),
                new Theme.Lines(LINE, HIGHLIGHT));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("examplepack", "big/" + path);
    }

    private static Quest quest(float x, float y, float size, @Nullable String shape, List<ResourceLocation> needs) {
        return new Quest(
                new QuestText.Literal("Quest at " + x + ", " + y),
                null,
                null,
                new Quest.Position(x, y),
                shape,
                size,
                new Dependencies.All(needs),
                Visibility.VISIBLE,
                null,
                Quest.TasksRequired.ALL,
                List.of(),
                List.of(),
                false,
                null,
                List.of(),
                null);
    }

    private static QuestMap map(Map<ResourceLocation, Quest> quests, List<ChapterManifest.Problem> problems) {
        QuestMap map = new QuestMap(CHAPTER, ChapterMap.of(CHAPTER, quests, problems), THEME);
        map.setBounds(0, 0, VIEW, VIEW);
        return map;
    }

    // side by side quests one unit apart, each depending on the one to its left.
    private static Map<ResourceLocation, Quest> grid(int side) {
        Map<ResourceLocation, Quest> quests = new LinkedHashMap<>();
        for (int row = 0; row < side; row++) {
            for (int column = 0; column < side; column++) {
                List<ResourceLocation> needs = column == 0 ? List.of() : List.of(id("q" + (column - 1) + "_" + row));
                quests.put(id("q" + column + "_" + row), quest(column, row, 0.75F, null, needs));
            }
        }
        return quests;
    }

    private static RecordingCanvas render(QuestMap map, int mouseX, int mouseY) {
        var canvas = new RecordingCanvas();
        map.render(canvas, mouseX, mouseY);
        return canvas;
    }

    private static <T> List<T> calls(RecordingCanvas canvas, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (RecordingCanvas.Call call : canvas.calls()) {
            if (type.isInstance(call)) {
                found.add(type.cast(call));
            }
        }
        return found;
    }

    private static List<RecordingCanvas.Sprite> shapes(RecordingCanvas canvas) {
        return calls(canvas, RecordingCanvas.Sprite.class).stream()
                .filter(sprite -> sprite.sprite().getPath().startsWith("theme/shape/"))
                .toList();
    }

    @Test
    void frameDrawsOnlyTheQuestsAndLinesOnScreen() {
        // Columns and rows 34 to 65 are on screen: column 34's 18-pixel square starts at x 3, column 66's at 771.
        QuestMap map = map(grid(100), List.of());

        RecordingCanvas canvas = render(map, -1, -1);

        int onScreen = 32 * 32;
        assertEquals(10_000, ChapterMap.of(CHAPTER, grid(100), List.of()).size);
        assertEquals(2 * onScreen, calls(canvas, RecordingCanvas.Sprite.class).size());
        // One line to each quest's left neighbour, and one from each quest in column 66 to its neighbour on screen.
        assertEquals(onScreen + 32, calls(canvas, RecordingCanvas.Line.class).size());
        assertEquals(2 * onScreen + onScreen + 32 + 2, canvas.calls().size());
    }

    @Test
    void drawCallsDependOnTheViewNotTheChapter() {
        // Both views show 32 by 32 quests with neighbours off screen on each side.
        List<RecordingCanvas.Call> small =
                render(map(grid(40), List.of()), -1, -1).calls();
        List<RecordingCanvas.Call> large =
                render(map(grid(100), List.of()), -1, -1).calls();

        assertEquals(small.size(), large.size());
    }

    @Test
    void nodeIsDrawnAtItsPositionWithItsSizeAndTheStateStyle() {
        QuestMap map = map(Map.of(id("a"), quest(0, 0, 2, null, List.of())), List.of());

        RecordingCanvas canvas = render(map, -1, -1);

        assertEquals(
                List.of(
                        new RecordingCanvas.PushScissor(0, 0, VIEW, VIEW),
                        new RecordingCanvas.Sprite(
                                sprite("theme/shape/locked"), 360, 360, 48, 48, color(QuestState.LOCKED)),
                        new RecordingCanvas.Sprite(sprite("theme/icon/locked"), 368, 368, 32, 32, 0xFFFFFFFF),
                        new RecordingCanvas.PopScissor()),
                canvas.calls());
    }

    @Test
    void questShapeReplacesTheStateShapeFromTheSameFolder() {
        QuestMap map = map(Map.of(id("a"), quest(0, 0, 1, "star", List.of())), List.of());

        assertEquals(
                sprite("theme/shape/star"),
                shapes(render(map, -1, -1)).getFirst().sprite());
    }

    @Test
    void lineToAQuestTheClientDoesNotHaveIsNotDrawn() {
        QuestMap map = map(
                Map.of(
                        id("a"), quest(0, 0, 1, null, List.of()),
                        id("b"), quest(2, 0, 1, null, List.of(id("a"), id("hidden")))),
                List.of());

        assertEquals(
                List.of(new RecordingCanvas.Line(360, 384, 408, 384, LINE)),
                calls(render(map, -1, -1), RecordingCanvas.Line.class));
    }

    @Test
    void hoverHighlightsTheQuestAndItsLines() {
        QuestMap map = map(
                Map.of(
                        id("a"), quest(0, 0, 1, null, List.of()),
                        id("b"), quest(2, 0, 1, null, List.of(id("a"))),
                        id("c"), quest(4, 0, 1, null, List.of())),
                List.of());

        RecordingCanvas canvas = render(map, 336, 384);

        List<RecordingCanvas.Line> lines = calls(canvas, RecordingCanvas.Line.class);
        assertEquals(new RecordingCanvas.Line(336, 384, 384, 384, HIGHLIGHT), lines.getFirst());
        // The outline: a square 2 pixels outside the 24-pixel node.
        assertEquals(
                List.of(
                        new RecordingCanvas.Line(322, 370, 349, 370, HIGHLIGHT),
                        new RecordingCanvas.Line(349, 370, 349, 397, HIGHLIGHT),
                        new RecordingCanvas.Line(349, 397, 322, 397, HIGHLIGHT),
                        new RecordingCanvas.Line(322, 397, 322, 370, HIGHLIGHT)),
                lines.subList(1, 5));
        assertTrue(canvas.texts().stream().anyMatch(text -> text.text().equals("Quest at 0.0, 0.0")));
        assertEquals(5, lines.size());
    }

    @Test
    void clickSelectsTheQuestUnderTheCursor() {
        QuestMap map = map(
                Map.of(id("a"), quest(0, 0, 1, null, List.of()), id("b"), quest(2, 0, 1, null, List.of())), List.of());
        render(map, 360, 384);

        assertTrue(map.mouseClicked(360, 384));
        map.mouseReleased();
        render(map, 384, 384);
        assertTrue(map.mouseClicked(384, 384));

        assertEquals(Optional.of(id("a")), map.selected());
        assertEquals(4, calls(render(map, -1, -1), RecordingCanvas.Line.class).size());
    }

    @Test
    void selectingAndDeselectingKeepsPanAndZoom() {
        QuestMap map = map(
                Map.of(id("a"), quest(0, 0, 1, null, List.of()), id("b"), quest(10, 0, 1, null, List.of())), List.of());
        map.mouseClicked(10, 10);
        map.mouseDragged(-24, 0);
        map.mouseReleased();
        map.mouseScrolled(100, 100, 1);
        List<RecordingCanvas.Sprite> before = shapes(render(map, -1, -1));

        map.select(id("b"));
        assertEquals(Optional.of(id("b")), map.selected());
        map.select(id("a"));
        map.deselect();

        assertEquals(Optional.empty(), map.selected());
        assertEquals(before, shapes(render(map, -1, -1)));
    }

    @Test
    void selectingAQuestNotInTheChapterKeepsTheSelection() {
        QuestMap map = map(Map.of(id("a"), quest(0, 0, 1, null, List.of())), List.of());
        map.select(id("a"));

        map.select(id("elsewhere"));

        assertEquals(Optional.of(id("a")), map.selected());
    }

    @Test
    void clickOutsideTheViewIsNotTheMaps() {
        QuestMap map = map(Map.of(id("a"), quest(0, 0, 1, null, List.of())), List.of());

        assertFalse(map.mouseClicked(VIEW, 10));
        assertFalse(map.mouseDragged(10, 10));
        assertFalse(map.mouseScrolled(-1, 10, 1));
        assertEquals(Optional.empty(), map.selected());
    }

    @Test
    void dragPansTheMap() {
        QuestMap map = map(
                Map.of(id("a"), quest(0, 0, 1, null, List.of()), id("b"), quest(10, 0, 1, null, List.of())), List.of());

        map.mouseClicked(10, 10);
        assertTrue(map.mouseDragged(-24, 0));
        assertTrue(map.mouseReleased());
        assertFalse(map.mouseDragged(-24, 0));

        // The quests' centres move from 264 and 504 to 240 and 480.
        assertEquals(
                List.of(228, 468),
                shapes(render(map, -1, -1)).stream()
                        .map(RecordingCanvas.Sprite::x)
                        .toList());
    }

    @Test
    void panningStopsWithTheViewCentreAtTheChapterEdge() {
        QuestMap map = map(
                Map.of(id("a"), quest(0, 0, 1, null, List.of()), id("b"), quest(10, 0, 1, null, List.of())), List.of());

        map.mouseClicked(10, 10);
        map.mouseDragged(10_000, 10_000);

        assertEquals(
                List.of(372, 612),
                shapes(render(map, -1, -1)).stream()
                        .map(RecordingCanvas.Sprite::x)
                        .toList());
    }

    @Test
    void wheelZoomsAroundTheCursor() {
        QuestMap map = map(
                Map.of(id("a"), quest(0, 0, 1, null, List.of()), id("b"), quest(10, 0, 1, null, List.of())), List.of());

        // Quest b's centre, at 504, stays under the cursor while its size goes from 24 to 30.
        assertTrue(map.mouseScrolled(504, 384, 1));

        RecordingCanvas.Sprite b = shapes(render(map, -1, -1)).getLast();
        assertEquals(30, b.width());
        assertEquals(504 - 15, b.x());
    }

    @Test
    void zoomStopsAtItsLimits() {
        QuestMap map = map(Map.of(id("a"), quest(0, 0, 1, null, List.of())), List.of());

        map.mouseScrolled(384, 384, 100);
        assertEquals(96, shapes(render(map, -1, -1)).getFirst().width());
        map.mouseScrolled(384, 384, -100);
        assertEquals(6, shapes(render(map, -1, -1)).getFirst().width());
    }

    @Test
    void operatorsSeeAnErrorNodeForASkippedQuestAndAWarningOnItsDependent() {
        List<ChapterManifest.Problem> problems = List.of(
                new ChapterManifest.Problem(
                        id("broken"),
                        new Quest.Position(0, 0),
                        new DecodeError("/title", DecodeError.Reason.MISSING_FIELD, "")),
                new ChapterManifest.Problem(
                        id("b"),
                        new Quest.Position(2, 0),
                        new DecodeError("/dependencies/0", DecodeError.Reason.SKIPPED_DEPENDENCY, "x")),
                new ChapterManifest.Problem(
                        id("unpositioned"), null, new DecodeError("", DecodeError.Reason.INVALID_VALUE, "")),
                new ChapterManifest.Problem(
                        ResourceLocation.fromNamespaceAndPath("examplepack", "other/c"),
                        new Quest.Position(0, 0),
                        new DecodeError("/title", DecodeError.Reason.MISSING_FIELD, "")));
        QuestMap map = map(Map.of(id("b"), quest(2, 0, 1, null, List.of(id("broken")))), problems);

        List<RecordingCanvas.Sprite> sprites = calls(render(map, -1, -1), RecordingCanvas.Sprite.class);

        int error = color(QuestState.ERROR);
        assertTrue(sprites.contains(new RecordingCanvas.Sprite(sprite("theme/shape/error"), 348, 372, 24, 24, error)));
        assertTrue(sprites.contains(new RecordingCanvas.Sprite(sprite("theme/icon/error"), 414, 366, 12, 12, error)));
        assertEquals(5, sprites.size());
    }

    @Test
    void hiddenQuestInACycleGetsNoErrorNode() {
        List<ChapterManifest.Problem> problems = List.of(new ChapterManifest.Problem(
                id("hidden"),
                new Quest.Position(0, 0),
                new DecodeError("/dependencies/0", DecodeError.Reason.DEPENDENCY_CYCLE, "x")));
        QuestMap map = map(Map.of(id("b"), quest(2, 0, 1, null, List.of())), problems);

        assertEquals(2, calls(render(map, -1, -1), RecordingCanvas.Sprite.class).size());
    }

    @Test
    void playersWithoutProblemsSeeNoErrorNodes() {
        QuestMap map = map(Map.of(id("b"), quest(2, 0, 1, null, List.of(id("broken")))), List.of());

        assertEquals(2, calls(render(map, -1, -1), RecordingCanvas.Sprite.class).size());
    }

    @Test
    void publicPartDecodesAndSkipsAQuestTheClientCanNotRead() {
        String json = "{\"examplepack:big/a\": {\"title\": \"A\", \"position\": [1, 2]},"
                + " \"examplepack:big/b\": {\"position\": [3, 4]}}";

        ChapterMap chapter = ChapterMap.decode(
                CHAPTER, json, Quest.codec(new TypeRegistry<>(), new TypeRegistry<>(), false), List.of());

        assertEquals(1, chapter.size);
        assertEquals(id("a"), chapter.ids[0]);
        assertEquals("A", chapter.titles[0]);
    }
}
