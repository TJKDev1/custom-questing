package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.client.render.QuestCanvas;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

// Draws a MarkupLayout and finds the piece under the mouse. Each item chip keeps one ItemStack while the view shows the
// same layout, so Ponder's "hold to ponder" can complete. See docs/COMPAT.md#hold-to-ponder.
public final class MarkupView {
    private static final String BOLD = "§l";
    private static final String ITALIC = "§o";

    private final MarkupSources sources;
    private final int color;
    private MarkupLayout layout = new MarkupLayout(List.of(), 0);
    // Per piece: the text with formatting codes for its style, or null for a chip or an image.
    private final List<@Nullable String> texts = new ArrayList<>();
    private final List<@Nullable ItemStack> stacks = new ArrayList<>();
    private final FloatArrayList widths = new FloatArrayList();
    private @Nullable ItemStack hovered;

    public MarkupView(MarkupSources sources, int color) {
        this.sources = sources;
        this.color = color;
    }

    public void show(MarkupLayout shown) {
        if (shown.equals(layout)) {
            return;
        }
        layout = shown;
        texts.clear();
        stacks.clear();
        widths.clear();
        for (MarkupLayout.Piece piece : shown.pieces()) {
            switch (piece) {
                case MarkupLayout.Text text -> addText(text.text(), text.bold(), text.italic());
                case MarkupLayout.QuestLink link -> addText(link.text(), link.bold(), link.italic());
                case MarkupLayout.Item item -> {
                    texts.add(null);
                    stacks.add(new ItemStack(BuiltInRegistries.ITEM.get(item.item())));
                    widths.add(MarkupLayout.ITEM_SIZE);
                }
                case MarkupLayout.Image image -> {
                    texts.add(null);
                    stacks.add(null);
                    widths.add(image.width());
                }
            }
        }
    }

    private void addText(String text, boolean bold, boolean italic) {
        texts.add((bold ? BOLD : "") + (italic ? ITALIC : "") + text);
        stacks.add(null);
        float width = 0;
        for (int i = 0; i < text.length(); i = text.offsetByCodePoints(i, 1)) {
            width += sources.advance(text.codePointAt(i), bold);
        }
        widths.add(width);
    }

    public int height() {
        return layout.height();
    }

    // left and top place the layout's origin. Pass a mouse position outside the layout when the mouse is over
    // something drawn above it. A quest link is underlined.
    // TODO(#395): draw images.
    public void render(QuestCanvas canvas, int left, int top, int mouseX, int mouseY) {
        hovered = null;
        List<MarkupLayout.Piece> pieces = layout.pieces();
        for (int i = 0; i < pieces.size(); i++) {
            MarkupLayout.Piece piece = pieces.get(i);
            int x = left + Math.round(piece.x());
            int y = top + piece.y();
            String text = texts.get(i);
            ItemStack stack = stacks.get(i);
            if (text != null) {
                canvas.text(text, x, y, color);
                if (piece instanceof MarkupLayout.QuestLink) {
                    int underline = y + TextLayout.LINE_HEIGHT - 1;
                    canvas.fill(x, underline, x + Math.round(widths.getFloat(i)), underline + 1, color);
                }
            } else if (stack != null) {
                canvas.item(stack, x, y);
                if (isOver(i, x, y, mouseX, mouseY)) {
                    hovered = stack;
                }
            }
        }
    }

    // Draws the tooltip of the item chip that render found under the mouse. Call it after popping any scissor around
    // the layout, so the tooltip isn't clipped.
    public void renderTooltip(QuestCanvas canvas, int mouseX, int mouseY) {
        if (hovered != null) {
            canvas.itemTooltip(hovered, mouseX, mouseY);
        }
    }

    public Optional<ResourceLocation> linkAt(int left, int top, double mouseX, double mouseY) {
        List<MarkupLayout.Piece> pieces = layout.pieces();
        for (int i = 0; i < pieces.size(); i++) {
            if (pieces.get(i) instanceof MarkupLayout.QuestLink link
                    && isOver(i, left + Math.round(link.x()), top + link.y(), mouseX, mouseY)) {
                return Optional.of(link.quest());
            }
        }
        return Optional.empty();
    }

    private boolean isOver(int piece, int x, int y, double mouseX, double mouseY) {
        int height = stacks.get(piece) != null ? MarkupLayout.ITEM_SIZE : TextLayout.LINE_HEIGHT;
        return mouseX >= x && mouseX < x + widths.getFloat(piece) && mouseY >= y && mouseY < y + height;
    }
}
