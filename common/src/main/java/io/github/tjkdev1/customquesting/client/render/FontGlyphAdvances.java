package io.github.tjkdev1.customquesting.client.render;

import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

// Each width is measured once and cached. A screen makes a new one when it opens, which picks up font changes from
// resource reloads and the theme's font. FormattedCharSequence.codepoint hands § over as a glyph, the way
// GuiGraphicsCanvas draws it; the
// String overload of stringWidth would read it as the start of a formatting code and measure 0.
public final class FontGlyphAdvances implements GlyphAdvances {
    private static final float UNMEASURED = -1;

    private final StringSplitter splitter;
    private final Style style;
    private final Int2FloatOpenHashMap advances = new Int2FloatOpenHashMap();

    public FontGlyphAdvances(StringSplitter splitter, ResourceLocation font) {
        this.splitter = splitter;
        style = Style.EMPTY.withFont(font);
        advances.defaultReturnValue(UNMEASURED);
    }

    @Override
    public float advance(int codePoint) {
        float advance = advances.get(codePoint);
        if (advance == UNMEASURED) {
            advance = splitter.stringWidth(FormattedCharSequence.codepoint(codePoint, style));
            advances.put(codePoint, advance);
        }
        return advance;
    }
}
