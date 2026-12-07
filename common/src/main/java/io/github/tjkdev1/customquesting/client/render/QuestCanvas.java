package io.github.tjkdev1.customquesting.client.render;

// Everything the mod draws on screen goes through this interface, so the port to 26.x rewrites one implementation.
// See docs/CODE_STYLE.md#porting. Coordinates are GUI pixels; colors are ARGB.
public interface QuestCanvas {
    void fill(int left, int top, int right, int bottom, int color);

    // Draws a label the way vanilla draws its own: '§' formatting codes apply, and right-to-left languages are shaped.
    void text(String text, int x, int y, int color);

    // Draws text.substring(start, end) exactly as stored, glyph after glyph, so x positions match GlyphAdvances. For
    // text the player edits.
    void plainText(String text, int start, int end, int x, int y, int color);

    // Scissor areas nest: each one is clipped to the one around it.
    void pushScissor(int left, int top, int right, int bottom);

    void popScissor();
}
