package io.github.tjkdev1.customquesting.client.render;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.jspecify.annotations.Nullable;

// One instance per screen, pointed at each frame's GuiGraphics, so drawing allocates nothing per frame.
final class GuiGraphicsCanvas implements QuestCanvas {
    private final Font font;
    private final TextRange range = new TextRange();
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

    // No shadow, in both text methods: the default theme is flat. See docs/DESIGN.md#default-theme.
    @Override
    public void text(String text, int x, int y, int color) {
        graphics().drawString(font, text, x, y, color, false);
    }

    @Override
    public void plainText(String text, int start, int end, int x, int y, int color) {
        range.set(text, start, end);
        graphics().drawString(font, range, x, y, color, false);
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

    // Part of a string as a FormattedCharSequence, reused for every draw. Like StringDecomposer.iterate, it draws
    // '§' as a character and a lone surrogate as U+FFFD.
    private static final class TextRange implements FormattedCharSequence {
        private static final int REPLACEMENT_CHARACTER = 0xFFFD;

        private String text = "";
        private int start;
        private int end;

        void set(String text, int start, int end) {
            this.text = text;
            this.start = start;
            this.end = end;
        }

        @Override
        public boolean accept(FormattedCharSink sink) {
            for (int i = start; i < end; ) {
                char c = text.charAt(i);
                int codePoint = c;
                if (Character.isHighSurrogate(c) && i + 1 < end && Character.isLowSurrogate(text.charAt(i + 1))) {
                    codePoint = Character.toCodePoint(c, text.charAt(i + 1));
                } else if (Character.isSurrogate(c)) {
                    codePoint = REPLACEMENT_CHARACTER;
                }
                if (!sink.accept(i, Style.EMPTY, codePoint)) {
                    return false;
                }
                i += Character.isSupplementaryCodePoint(codePoint) ? 2 : 1;
            }
            return true;
        }
    }
}
