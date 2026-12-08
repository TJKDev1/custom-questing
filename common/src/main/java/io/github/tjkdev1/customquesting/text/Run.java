package io.github.tjkdev1.customquesting.text;

public sealed interface Run {
    record Text(String text, boolean bold, boolean italic) implements Run {}

    // The source is the tag as written, which the layout shows when it can't render the tag.
    record Tag(TextTag tag, String source, boolean bold, boolean italic) implements Run {}

    record LineBreak() implements Run {}
}
