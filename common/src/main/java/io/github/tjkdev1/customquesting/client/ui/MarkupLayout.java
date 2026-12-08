package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.text.Block;
import io.github.tjkdev1.customquesting.text.Run;
import io.github.tjkdev1.customquesting.text.TextTag;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// Quest text laid out to a width. Lines break by the rules of TextLayout, with each item chip and image as one
// character that never breaks. A line is as tall as its tallest piece, and each piece is centered on it. Blocks are
// a blank line apart, except list items that follow each other.
public record MarkupLayout(List<Piece> pieces, int height) {
    static final int ITEM_SIZE = 16;
    private static final String BULLET = "• ";

    public MarkupLayout {
        pieces = List.copyOf(pieces);
    }

    public static MarkupLayout of(List<Block> blocks, int width, MarkupSources sources) {
        return new Typesetter(width, sources).layout(blocks);
    }

    public sealed interface Piece {
        float x();

        int y();
    }

    public record Text(String text, float x, int y, boolean bold, boolean italic) implements Piece {}

    // Selects the quest on click. A quest the player can't see gets a Text piece instead.
    public record QuestLink(ResourceLocation quest, String text, float x, int y, boolean bold, boolean italic)
            implements Piece {}

    // The screen shows the item's tooltip on hover.
    public record Item(ResourceLocation item, float x, int y) implements Piece {}

    public record Image(ResourceLocation path, float x, int y, int width, int height) implements Piece {}

    private sealed interface Atom {}

    private record Glyph(int codePoint, float advance, int segment) implements Atom {}

    private record Box(TextTag tag, int width, int height) implements Atom {}

    private record Break() implements Atom {}

    private record Segment(@Nullable ResourceLocation quest, boolean bold, boolean italic) {}

    private static final class Typesetter {
        private final int width;
        private final MarkupSources sources;
        private final List<Piece> pieces = new ArrayList<>();
        private final List<Atom> atoms = new ArrayList<>();
        private final List<Segment> segments = new ArrayList<>();
        private final IntArrayList lineStarts = new IntArrayList();
        private final IntArrayList lineEnds = new IntArrayList();
        private int top;

        private Typesetter(int width, MarkupSources sources) {
            this.width = width;
            this.sources = sources;
        }

        private MarkupLayout layout(List<Block> blocks) {
            boolean previousIsListItem = false;
            for (int i = 0; i < blocks.size(); i++) {
                Block block = blocks.get(i);
                boolean isListItem = !(block instanceof Block.Paragraph);
                if (i > 0 && !(previousIsListItem && isListItem)) {
                    top += TextArea.LINE_HEIGHT;
                }
                String marker = switch (block) {
                    case Block.Paragraph paragraph -> "";
                    case Block.Bullet bullet -> BULLET;
                    case Block.Numbered numbered -> numbered.number() + ". ";
                };
                block(marker, block.runs());
                previousIsListItem = isListItem;
            }
            return new MarkupLayout(pieces, top);
        }

        private void block(String marker, List<Run> runs) {
            float indent = 0;
            for (int i = 0; i < marker.length(); i = marker.offsetByCodePoints(i, 1)) {
                indent += sources.advance(marker.codePointAt(i), false);
            }
            float lineWidth = Math.max(width - indent, 1);
            atoms.clear();
            segments.clear();
            for (Run run : runs) {
                switch (run) {
                    case Run.Text text -> glyphs(text.text(), new Segment(null, text.bold(), text.italic()));
                    case Run.Tag tag -> tag(tag, lineWidth);
                    case Run.LineBreak lineBreak -> atoms.add(new Break());
                }
            }
            breakLines(lineWidth);
            for (int line = 0; line < lineStarts.size(); line++) {
                line(lineStarts.getInt(line), lineEnds.getInt(line), indent, line == 0 ? marker : "");
            }
        }

        private void tag(Run.Tag run, float lineWidth) {
            var plain = new Segment(null, run.bold(), run.italic());
            switch (run.tag()) {
                case TextTag.Item item -> atoms.add(new Box(item, ITEM_SIZE, ITEM_SIZE));
                case TextTag.Image image -> {
                    int imageWidth = Math.min(image.width(), (int) lineWidth);
                    atoms.add(new Box(image, imageWidth, sources.imageHeight(image.path(), imageWidth)));
                }
                case TextTag.Quest quest ->
                    sources.questTitle(quest.id())
                            .ifPresentOrElse(
                                    title -> glyphs(
                                            title,
                                            sources.canSee(quest.id())
                                                    ? new Segment(quest.id(), run.bold(), run.italic())
                                                    : plain),
                                    () -> glyphs(run.source(), plain));
                case TextTag.Key key -> glyphs(sources.keyName(key.id()).orElse(run.source()), plain);
            }
        }

        // Text next to text of the same style shares a segment, so it becomes one piece.
        private void glyphs(String text, Segment segment) {
            if (segments.isEmpty() || !segments.getLast().equals(segment)) {
                segments.add(segment);
            }
            int index = segments.size() - 1;
            text.codePoints()
                    .forEach(codePoint ->
                            atoms.add(new Glyph(codePoint, sources.advance(codePoint, segment.bold()), index)));
        }

        // TextLayout.layout over atoms instead of characters.
        private void breakLines(float lineWidth) {
            lineStarts.clear();
            lineEnds.clear();
            int count = atoms.size();
            int start = 0;
            while (start < count) {
                int end = count;
                int next = count;
                float x = 0;
                int lastSpace = -1;
                boolean hasVisibleAtom = false;
                line:
                for (int i = start; i < count; i++) {
                    float advance;
                    switch (atoms.get(i)) {
                        case Break lineBreak -> {
                            end = i;
                            next = i + 1;
                            break line;
                        }
                        case Glyph glyph -> {
                            if (glyph.codePoint() == ' ') {
                                lastSpace = i;
                            }
                            advance = glyph.advance();
                        }
                        case Box box -> advance = box.width();
                    }
                    x += advance;
                    if (hasVisibleAtom && x > lineWidth) {
                        end = lastSpace == -1 ? i : lastSpace;
                        next = lastSpace == -1 ? i : lastSpace + 1;
                        break;
                    }
                    hasVisibleAtom |= advance != 0;
                }
                lineStarts.add(start);
                lineEnds.add(end);
                start = next;
            }
            if (count == 0) {
                lineStarts.add(0);
                lineEnds.add(0);
            }
        }

        private void line(int start, int end, float indent, String marker) {
            int height = TextArea.LINE_HEIGHT;
            for (int i = start; i < end; i++) {
                if (atoms.get(i) instanceof Box box) {
                    height = Math.max(height, box.height());
                }
            }
            int textY = top + (height - TextArea.LINE_HEIGHT) / 2;
            if (!marker.isEmpty()) {
                pieces.add(new Text(marker, 0, textY, false, false));
            }
            float x = indent;
            int i = start;
            while (i < end) {
                switch (atoms.get(i)) {
                    case Box box -> {
                        int y = top + (height - box.height()) / 2;
                        pieces.add(
                                switch (box.tag()) {
                                    case TextTag.Item item -> new Item(item.id(), x, y);
                                    case TextTag.Image image ->
                                        new Image(image.path(), x, y, box.width(), box.height());
                                    case TextTag.Quest quest -> throw new IllegalStateException("A quest link is text");
                                    case TextTag.Key key -> throw new IllegalStateException("A key name is text");
                                });
                        x += box.width();
                        i++;
                    }
                    case Glyph first -> {
                        float textX = x;
                        var text = new StringBuilder();
                        while (i < end && atoms.get(i) instanceof Glyph glyph && glyph.segment() == first.segment()) {
                            text.appendCodePoint(glyph.codePoint());
                            x += glyph.advance();
                            i++;
                        }
                        Segment segment = segments.get(first.segment());
                        ResourceLocation quest = segment.quest();
                        pieces.add(
                                quest == null
                                        ? new Text(text.toString(), textX, textY, segment.bold(), segment.italic())
                                        : new QuestLink(
                                                quest,
                                                text.toString(),
                                                textX,
                                                textY,
                                                segment.bold(),
                                                segment.italic()));
                    }
                    case Break lineBreak -> throw new IllegalStateException("A line ends before its line break");
                }
            }
            top += height;
        }
    }
}
