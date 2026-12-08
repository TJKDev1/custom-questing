package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.client.render.GlyphAdvances;
import it.unimi.dsi.fastutil.ints.IntArrayList;

// Splits plain text into lines that fit a width, by the rules of vanilla's StringSplitter.splitLines: a line ends at
// '\n', or after the last space that fits, or inside a word longer than the line. The space or '\n' a line ends at
// belongs to neither line. Unlike vanilla, '§' is an ordinary character here, and text ending in '\n' gets an empty
// last line for the caret.
public final class TextLayout {
    // Font.lineHeight, which is the same for every font Minecraft ships.
    static final int LINE_HEIGHT = 9;

    private final GlyphAdvances widths;
    private final IntArrayList starts = new IntArrayList();
    private final IntArrayList ends = new IntArrayList();
    private String text = "";

    public TextLayout(GlyphAdvances widths) {
        this.widths = widths;
        layout("", 0);
    }

    public void layout(String text, int width) {
        this.text = text;
        starts.clear();
        ends.clear();
        float maxWidth = Math.max(width, 1);
        int length = text.length();
        int start = 0;
        while (start < length) {
            int end = length;
            int next = length;
            float lineWidth = 0;
            int lastSpace = -1;
            boolean hasVisibleCharacter = false;
            for (int i = start; i < length; ) {
                int codePoint = text.codePointAt(i);
                if (codePoint == '\n') {
                    end = i;
                    next = i + 1;
                    break;
                }
                if (codePoint == ' ') {
                    lastSpace = i;
                }
                float advance = widths.advance(codePoint);
                lineWidth += advance;
                if (hasVisibleCharacter && lineWidth > maxWidth) {
                    end = lastSpace == -1 ? i : lastSpace;
                    next = lastSpace == -1 ? i : lastSpace + 1;
                    break;
                }
                hasVisibleCharacter |= advance != 0;
                i += Character.charCount(codePoint);
            }
            starts.add(start);
            ends.add(end);
            start = next;
        }
        if (length == 0 || text.charAt(length - 1) == '\n') {
            starts.add(length);
            ends.add(length);
        }
    }

    public int lineCount() {
        return starts.size();
    }

    public int lineStart(int line) {
        return starts.getInt(line);
    }

    public int lineEnd(int line) {
        return ends.getInt(line);
    }

    // The last line starting at or before the index. Where a word longer than the line was split, the index between
    // the two parts belongs to the second line.
    public int lineOf(int index) {
        int low = 0;
        int high = starts.size() - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (starts.getInt(middle) <= index) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low;
    }

    // Distance from the start of the index's line to the index.
    public float x(int index) {
        int line = lineOf(index);
        return width(lineStart(line), Math.min(index, lineEnd(line)));
    }

    public float width(int start, int end) {
        float width = 0;
        for (int i = start; i < end; ) {
            int codePoint = text.codePointAt(i);
            width += widths.advance(codePoint);
            i += Character.charCount(codePoint);
        }
        return width;
    }

    // The last index the caret can take on the line. Where a word longer than the line was split, the line's end is
    // the next line's start, so the caret stops before the line's last character.
    public int caretEnd(int line) {
        int end = lineEnd(line);
        if (line + 1 < lineCount() && lineStart(line + 1) == end && end > lineStart(line)) {
            return text.offsetByCodePoints(end, -1);
        }
        return end;
    }

    // The caret index on the line nearest to x, never inside a surrogate pair.
    public int indexAt(int line, float x) {
        int end = caretEnd(line);
        float left = 0;
        for (int i = lineStart(line); i < end; ) {
            int codePoint = text.codePointAt(i);
            float advance = widths.advance(codePoint);
            if (x < left + advance / 2) {
                return i;
            }
            left += advance;
            i += Character.charCount(codePoint);
        }
        return end;
    }
}
