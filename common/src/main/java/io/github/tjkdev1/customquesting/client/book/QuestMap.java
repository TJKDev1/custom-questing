package io.github.tjkdev1.customquesting.client.book;

import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.client.render.QuestCanvas;
import io.github.tjkdev1.customquesting.client.sync.SyncedProgress;
import io.github.tjkdev1.customquesting.client.theme.Theme;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestState;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// The selected chapter's map: drag to pan, wheel to zoom around the cursor, click to select a quest. Each frame draws
// only the nodes the chapter's grid finds on screen, and the lines that touch them. See docs/DESIGN.md#client.
final class QuestMap {
    private static final float MIN_ZOOM = 0.25F;
    private static final float MAX_ZOOM = 4;
    private static final float ZOOM_STEP = 1.25F;
    private static final int MIN_NODE_SIZE = 2;
    private static final int OUTLINE_GAP = 2;
    // Room for a line of vanilla's 8-pixel-tall glyphs and a 4-pixel margin.
    private static final int TEXT_LINE = 12;
    private static final int TEXT_COLOR = 0xFFE0E0E0;

    private final ResourceLocation chapterId;
    private final ChapterMap chapter;
    private final Theme theme;
    private final QuestState[] states;
    // A quest's own shape, one sprite per state: the key names a sprite in the folder of the state's shape.
    private final List<@Nullable Map<QuestState, ResourceLocation>> shapes;
    private final int[] visible;
    private final int[] seen;
    private int frame;
    private int progressChanges = -1;
    private int left;
    private int top;
    private int right;
    private int bottom;
    private float zoom = 1;
    private float centerX;
    private float centerY;
    private int hovered = -1;
    private int selected = -1;
    private boolean dragging;

    QuestMap(ResourceLocation chapterId, ChapterMap chapter, Theme theme) {
        this.chapterId = chapterId;
        this.chapter = chapter;
        this.theme = theme;
        states = new QuestState[chapter.size];
        shapes = new ArrayList<>(chapter.size);
        Map<String, Map<QuestState, ResourceLocation>> shapesByKey = new HashMap<>();
        for (int node = 0; node < chapter.size; node++) {
            states[node] = chapter.isError(node) ? QuestState.ERROR : QuestState.LOCKED;
            Quest quest = chapter.quests[node];
            String key = quest == null ? null : quest.shape();
            shapes.add(key == null ? null : shapesByKey.computeIfAbsent(key, this::shapes));
        }
        visible = new int[chapter.size];
        seen = new int[chapter.size];
        centerX = (chapter.minX + chapter.maxX) / 2;
        centerY = (chapter.minY + chapter.maxY) / 2;
    }

    private Map<QuestState, ResourceLocation> shapes(String key) {
        var found = new EnumMap<QuestState, ResourceLocation>(QuestState.class);
        for (QuestState state : QuestState.values()) {
            ResourceLocation shape = theme.style(state).shape();
            String folder = shape.getPath().substring(0, shape.getPath().lastIndexOf('/') + 1);
            found.put(state, ResourceLocation.fromNamespaceAndPath(shape.getNamespace(), folder + key));
        }
        return found;
    }

    void setBounds(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    Optional<ResourceLocation> selected() {
        return selected < 0 ? Optional.empty() : Optional.of(chapter.ids[selected]);
    }

    // Leaves the view where it is, so the player keeps their pan and zoom.
    void select(ResourceLocation quest) {
        int node = chapter.indexOf(quest);
        if (node >= 0) {
            selected = node;
        }
    }

    void deselect() {
        selected = -1;
    }

    // Reads states again only when the server sent this chapter's progress since the last call.
    void update(SyncedProgress progress) {
        boolean current = progress.chapter().filter(chapterId::equals).isPresent();
        int changes = current ? progress.changes() : -1;
        if (changes == progressChanges) {
            return;
        }
        progressChanges = changes;
        for (int node = 0; node < chapter.size; node++) {
            Quest quest = chapter.quests[node];
            if (quest != null) {
                states[node] = current ? progress.state(chapter.ids[node], quest) : QuestState.LOCKED;
            }
        }
    }

    private float scale() {
        return Theme.NodeStyle.SIZE * zoom;
    }

    private float screenX(float mapX) {
        return (left + right) / 2F + (mapX - centerX) * scale();
    }

    private float screenY(float mapY) {
        return (top + bottom) / 2F + (mapY - centerY) * scale();
    }

    private boolean isInside(double x, double y) {
        return x >= left && x < right && y >= top && y < bottom;
    }

    @HotPath
    void render(QuestCanvas canvas, int mouseX, int mouseY) {
        float scale = scale();
        int count = chapter.query(
                centerX + (left - (left + right) / 2F) / scale,
                centerY + (top - (top + bottom) / 2F) / scale,
                centerX + (right - (left + right) / 2F) / scale,
                centerY + (bottom - (top + bottom) / 2F) / scale,
                visible);
        frame++;
        hovered = -1;
        boolean mouseInside = isInside(mouseX, mouseY);
        for (int i = 0; i < count; i++) {
            int node = visible[i];
            seen[node] = frame;
            float half = chapter.half[node] * scale;
            if (mouseInside
                    && Math.abs(mouseX - screenX(chapter.x[node])) <= half
                    && Math.abs(mouseY - screenY(chapter.y[node])) <= half) {
                hovered = node;
            }
        }
        canvas.pushScissor(left, top, right, bottom);
        // Every line first, so they reach the GPU as one draw.
        for (int i = 0; i < count; i++) {
            int node = visible[i];
            for (int k = chapter.dependencyStart[node]; k < chapter.dependencyStart[node + 1]; k++) {
                line(canvas, node, chapter.dependencies[k]);
            }
            for (int k = chapter.dependentStart[node]; k < chapter.dependentStart[node + 1]; k++) {
                int dependent = chapter.dependents[k];
                // A dependent on screen draws the line itself.
                if (seen[dependent] != frame) {
                    line(canvas, dependent, node);
                }
            }
        }
        for (int i = 0; i < count; i++) {
            drawNode(canvas, visible[i]);
        }
        if (selected >= 0 && seen[selected] == frame) {
            outline(canvas, selected);
        }
        if (hovered >= 0) {
            outline(canvas, hovered);
            String problem = chapter.problems[hovered];
            int textTop = bottom - TEXT_LINE;
            if (problem != null) {
                canvas.text(problem, left + 4, textTop, TEXT_COLOR);
                textTop -= TEXT_LINE;
            }
            canvas.text(chapter.titles[hovered], left + 4, textTop, TEXT_COLOR);
        }
        canvas.popScissor();
    }

    @HotPath
    private void line(QuestCanvas canvas, int dependent, int dependency) {
        Theme.Lines lines = theme.lines();
        int color = dependent == hovered || dependency == hovered ? lines.highlight() : lines.color();
        canvas.line(
                screenX(chapter.x[dependency]),
                screenY(chapter.y[dependency]),
                screenX(chapter.x[dependent]),
                screenY(chapter.y[dependent]),
                color);
    }

    private int nodeSize(int node) {
        return Math.max(MIN_NODE_SIZE, Math.round(2 * chapter.half[node] * scale()));
    }

    @HotPath
    private void drawNode(QuestCanvas canvas, int node) {
        int size = nodeSize(node);
        int x = Math.round(screenX(chapter.x[node]) - size / 2F);
        int y = Math.round(screenY(chapter.y[node]) - size / 2F);
        QuestState state = states[node];
        Theme.NodeStyle style = theme.style(state);
        Map<QuestState, ResourceLocation> own = shapes.get(node);
        ResourceLocation shape = own == null ? null : own.get(state);
        style.draw(canvas, shape == null ? style.shape() : shape, x, y, size);
        // A warning on a quest that loaded: the error icon on the node's corner, for operators only.
        if (chapter.problems[node] != null && !chapter.isError(node)) {
            Theme.NodeStyle error = theme.style(QuestState.ERROR);
            int marker = Math.max(MIN_NODE_SIZE, size / 2);
            canvas.sprite(error.icon(), x + size - marker / 2, y - marker / 2, marker, marker, error.color());
        }
    }

    @HotPath
    private void outline(QuestCanvas canvas, int node) {
        int size = nodeSize(node);
        float x0 = Math.round(screenX(chapter.x[node]) - size / 2F) - OUTLINE_GAP;
        float y0 = Math.round(screenY(chapter.y[node]) - size / 2F) - OUTLINE_GAP;
        float x1 = x0 + size + 2 * OUTLINE_GAP - 1;
        float y1 = y0 + size + 2 * OUTLINE_GAP - 1;
        int color = theme.lines().highlight();
        canvas.line(x0, y0, x1, y0, color);
        canvas.line(x1, y0, x1, y1, color);
        canvas.line(x1, y1, x0, y1, color);
        canvas.line(x0, y1, x0, y0, color);
    }

    boolean mouseClicked(double mouseX, double mouseY) {
        if (!isInside(mouseX, mouseY)) {
            return false;
        }
        if (hovered >= 0) {
            selected = hovered;
        }
        dragging = true;
        return true;
    }

    boolean mouseDragged(double dragX, double dragY) {
        if (!dragging) {
            return false;
        }
        centerX -= (float) dragX / scale();
        centerY -= (float) dragY / scale();
        keepChapterInView();
        return true;
    }

    boolean mouseReleased() {
        boolean was = dragging;
        dragging = false;
        return was;
    }

    // The map point under the cursor stays under it.
    boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (!isInside(mouseX, mouseY)) {
            return false;
        }
        float offsetX = (float) mouseX - (left + right) / 2F;
        float offsetY = (float) mouseY - (top + bottom) / 2F;
        float pointX = centerX + offsetX / scale();
        float pointY = centerY + offsetY / scale();
        zoom = Math.clamp(zoom * (float) Math.pow(ZOOM_STEP, scrollY), MIN_ZOOM, MAX_ZOOM);
        centerX = pointX - offsetX / scale();
        centerY = pointY - offsetY / scale();
        keepChapterInView();
        return true;
    }

    // The centre of the view stays over the chapter, so the player can't lose it off screen.
    private void keepChapterInView() {
        centerX = Math.clamp(centerX, chapter.minX, chapter.maxX);
        centerY = Math.clamp(centerY, chapter.minY, chapter.maxY);
    }
}
