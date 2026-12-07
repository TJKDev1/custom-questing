package io.github.tjkdev1.customquesting.client.editor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

// The advance of code points in a font, plain and bold, as the web editor reads it from editor-data/glyph-widths.json.
// Ranges are in order and don't overlap. Neighbouring code points with the same advances share a range.
public record GlyphWidths(List<Range> ranges) {
    public static final Codec<GlyphWidths> CODEC = Range.CODEC
            .listOf()
            .fieldOf("ranges")
            .xmap(GlyphWidths::new, GlyphWidths::ranges)
            .codec();

    private static final Style BOLD = Style.EMPTY.withBold(true);

    // Measures through the splitter's width provider, the one Font.split wraps with. FormattedCharSequence.codepoint
    // hands each code point over as is, so § and surrogates are measured instead of read as formatting or replaced.
    // The code points must be in ascending order without repeats.
    public static GlyphWidths measure(StringSplitter splitter, IntStream codePoints) {
        var ranges = new ArrayList<Range>();
        codePoints.forEach(codePoint -> {
            float advance = advance(splitter, codePoint, Style.EMPTY);
            float boldAdvance = advance(splitter, codePoint, BOLD);
            int last = ranges.size() - 1;
            if (last >= 0 && ranges.get(last).isContinuedBy(codePoint, advance, boldAdvance)) {
                ranges.set(last, ranges.get(last).withLast(codePoint));
            } else {
                ranges.add(new Range(codePoint, codePoint, advance, boldAdvance));
            }
        });
        return new GlyphWidths(List.copyOf(ranges));
    }

    private static float advance(StringSplitter splitter, int codePoint, Style style) {
        return splitter.stringWidth(FormattedCharSequence.codepoint(codePoint, style));
    }

    public record Range(int first, int last, float advance, float boldAdvance) {
        static final Codec<Range> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.INT.fieldOf("first").forGetter(Range::first),
                        Codec.INT.fieldOf("last").forGetter(Range::last),
                        Codec.FLOAT.fieldOf("advance").forGetter(Range::advance),
                        Codec.FLOAT.fieldOf("bold_advance").forGetter(Range::boldAdvance))
                .apply(instance, Range::new));

        private boolean isContinuedBy(int codePoint, float nextAdvance, float nextBoldAdvance) {
            return codePoint == last + 1 && nextAdvance == advance && nextBoldAdvance == boldAdvance;
        }

        private Range withLast(int codePoint) {
            return new Range(first, codePoint, advance, boldAdvance);
        }
    }
}
