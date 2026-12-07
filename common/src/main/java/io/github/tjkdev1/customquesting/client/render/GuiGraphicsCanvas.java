package io.github.tjkdev1.customquesting.client.render;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.jspecify.annotations.Nullable;

// One instance per screen, pointed at each frame's GuiGraphics, so drawing allocates nothing per frame.
final class GuiGraphicsCanvas implements QuestCanvas {
    private final Font font;
    private @Nullable GuiGraphics graphics;

    GuiGraphicsCanvas(Font font) {
        this.font = font;
    }

    void begin(GuiGraphics graphics) {
        this.graphics = graphics;
    }

    void end() {
        graphics = null;
    }

    @Override
    public void fill(int left, int top, int right, int bottom, int color) {
        graphics().fill(left, top, right, bottom, color);
    }

    // No shadow: the default theme is flat. See docs/DESIGN.md#default-theme.
    @Override
    public void text(String text, int x, int y, int color) {
        graphics().drawString(font, text, x, y, color, false);
    }

    @Override
    public void pushScissor(int left, int top, int right, int bottom) {
        graphics().enableScissor(left, top, right, bottom);
    }

    @Override
    public void popScissor() {
        graphics().disableScissor();
    }

    private GuiGraphics graphics() {
        if (graphics == null) {
            throw new IllegalStateException("Drew on a canvas outside Screen.render");
        }
        return graphics;
    }
}
