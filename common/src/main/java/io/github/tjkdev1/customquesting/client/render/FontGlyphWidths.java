package io.github.tjkdev1.customquesting.client.render;

import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import net.minecraft.client.gui.Font;

// Measuring through Font allocates a string per character, so each width is measured once. A screen makes a new one
// when it opens, which picks up font changes from resource reloads.
public final class FontGlyphWidths implements GlyphWidths {
    private static final float UNMEASURED = -1;

    private final Font font;
    private final Int2FloatOpenHashMap advances = new Int2FloatOpenHashMap();

    public FontGlyphWidths(Font font) {
        this.font = font;
        advances.defaultReturnValue(UNMEASURED);
    }

    @Override
    public float advance(int codePoint) {
        float advance = advances.get(codePoint);
        if (advance == UNMEASURED) {
            advance = font.getSplitter().stringWidth(Character.toString(codePoint));
            advances.put(codePoint, advance);
        }
        return advance;
    }
}
