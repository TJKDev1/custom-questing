package io.github.tjkdev1.customquesting.client.render;

import java.util.ArrayList;
import java.util.List;

// Records draw calls instead of drawing, so tests can count and inspect what a widget draws in one frame.
public final class RecordingCanvas implements QuestCanvas {
    public sealed interface Call {}

    public record Fill(int left, int top, int right, int bottom, int color) implements Call {}

    public record Text(String text, int x, int y, int color) implements Call {}

    public record PlainText(String text, int x, int y, int color) implements Call {}

    public record PushScissor(int left, int top, int right, int bottom) implements Call {}

    public record PopScissor() implements Call {}

    private final List<Call> calls = new ArrayList<>();

    public List<Call> calls() {
        return calls;
    }

    public List<Text> texts() {
        List<Text> texts = new ArrayList<>();
        for (Call call : calls) {
            if (call instanceof Text text) {
                texts.add(text);
            }
        }
        return texts;
    }

    public List<PlainText> plainTexts() {
        List<PlainText> texts = new ArrayList<>();
        for (Call call : calls) {
            if (call instanceof PlainText text) {
                texts.add(text);
            }
        }
        return texts;
    }

    @Override
    public void fill(int left, int top, int right, int bottom, int color) {
        calls.add(new Fill(left, top, right, bottom, color));
    }

    @Override
    public void text(String text, int x, int y, int color) {
        calls.add(new Text(text, x, y, color));
    }

    @Override
    public void plainText(String text, int start, int end, int x, int y, int color) {
        calls.add(new PlainText(text.substring(start, end), x, y, color));
    }

    @Override
    public void pushScissor(int left, int top, int right, int bottom) {
        calls.add(new PushScissor(left, top, right, bottom));
    }

    @Override
    public void popScissor() {
        calls.add(new PopScissor());
    }
}
