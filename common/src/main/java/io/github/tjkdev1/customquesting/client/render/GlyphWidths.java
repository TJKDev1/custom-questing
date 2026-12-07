package io.github.tjkdev1.customquesting.client.render;

// How far the font advances after each character, in GUI pixels.
@FunctionalInterface
public interface GlyphWidths {
    float advance(int codePoint);
}
