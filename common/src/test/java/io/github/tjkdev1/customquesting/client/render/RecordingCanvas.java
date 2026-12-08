package io.github.tjkdev1.customquesting.client.render;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

// Records draw calls instead of drawing, so tests can count and inspect what a widget draws in one frame.
public final class RecordingCanvas implements QuestCanvas {
    public sealed interface Call {}

    public record Fill(int left, int top, int right, int bottom, int color) implements Call {}

    public record Text(String text, int x, int y, int color) implements Call {}

    public record PlainText(String text, int x, int y, int color) implements Call {}

    public record Sprite(ResourceLocation sprite, int x, int y, int width, int height, int color) implements Call {}

    public record NineSlice(ResourceLocation sprite, int x, int y, int width, int height, int border) implements Call {}

    // ItemStack doesn't override equals, so two of these are equal only when they hold the same stack instance.
    public record Item(ItemStack stack, int x, int y) implements Call {}

    public record ItemTooltip(ItemStack stack, int mouseX, int mouseY) implements Call {}

    public record Line(float fromX, float fromY, float toX, float toY, int color) implements Call {}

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
    public void sprite(ResourceLocation sprite, int x, int y, int width, int height, int color) {
        calls.add(new Sprite(sprite, x, y, width, height, color));
    }

    @Override
    public void nineSlice(ResourceLocation sprite, int x, int y, int width, int height, int border) {
        calls.add(new NineSlice(sprite, x, y, width, height, border));
    }

    @Override
    public void item(ItemStack stack, int x, int y) {
        calls.add(new Item(stack, x, y));
    }

    @Override
    public void itemTooltip(ItemStack stack, int mouseX, int mouseY) {
        calls.add(new ItemTooltip(stack, mouseX, mouseY));
    }

    @Override
    public void line(float fromX, float fromY, float toX, float toY, int color) {
        calls.add(new Line(fromX, fromY, toX, toY, color));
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
