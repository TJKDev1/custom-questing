package io.github.tjkdev1.customquesting.client.render;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

// Everything the mod draws on screen goes through this interface, so the port to 26.x rewrites one implementation.
// See docs/CODE_STYLE.md#porting. Coordinates are GUI pixels; colors are ARGB. Sprites are ids in the GUI sprite
// atlas, which holds every texture under textures/gui/sprites.
public interface QuestCanvas {
    void fill(int left, int top, int right, int bottom, int color);

    // Draws a label the way vanilla draws its own: '§' formatting codes apply, and right-to-left languages are shaped.
    void text(String text, int x, int y, int color);

    // Draws text.substring(start, end) exactly as stored, glyph after glyph, so x positions match GlyphAdvances. For
    // text the player edits.
    void plainText(String text, int start, int end, int x, int y, int color);

    // Scales the sprite as its .mcmeta says: stretched by default, or tiled or nine-sliced. Each pixel is multiplied by
    // the color, so 0xFFFFFFFF draws the sprite as it is.
    void sprite(ResourceLocation sprite, int x, int y, int width, int height, int color);

    // Draws the corners unscaled and stretches the edges and middle, ignoring any scaling in the sprite's .mcmeta, so
    // a theme file can set the border. The border is in sprite pixels and less than half the sprite's size.
    void nineSlice(ResourceLocation sprite, int x, int y, int width, int height, int border);

    void item(ItemStack stack, int x, int y);

    // Pass the same ItemStack instance every frame, or Ponder's "hold to ponder" never completes. See
    // docs/COMPAT.md#hold-to-ponder.
    void itemTooltip(ItemStack stack, int mouseX, int mouseY);

    // One screen pixel wide at every GUI scale. Lines drawn one after another reach the GPU as one draw.
    void line(float fromX, float fromY, float toX, float toY, int color);

    // Scissor areas nest: each one is clipped to the one around it.
    void pushScissor(int left, int top, int right, int bottom);

    void popScissor();
}
