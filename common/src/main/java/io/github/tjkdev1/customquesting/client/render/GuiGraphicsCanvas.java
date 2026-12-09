package io.github.tjkdev1.customquesting.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.StringDecomposer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

// One instance per screen, pointed at each frame's GuiGraphics, so drawing allocates nothing per frame.
final class GuiGraphicsCanvas implements QuestCanvas {
    private final Font font;
    private final FormattedText formatted;
    private final TextRange range;
    private final float[] sliceX = new float[4];
    private final float[] sliceY = new float[4];
    private final float[] sliceU = new float[4];
    private final float[] sliceV = new float[4];
    private @Nullable GuiGraphics graphics;
    private float halfLineWidth;
    // GuiGraphics draws each fill as soon as it's added. Lines stay in its buffer until another operation or the end
    // of the frame, so a run of lines is one draw.
    private boolean linesPending;

    GuiGraphicsCanvas(Font font, ResourceLocation fontId) {
        this.font = font;
        Style style = Style.EMPTY.withFont(fontId);
        formatted = new FormattedText(style);
        range = new TextRange(style);
    }

    void begin(GuiGraphics graphics) {
        this.graphics = graphics;
        halfLineWidth = (float) (0.5 / Minecraft.getInstance().getWindow().getGuiScale());
    }

    void end() {
        flushLines();
        graphics = null;
    }

    @Override
    public void fill(int left, int top, int right, int bottom, int color) {
        flushLines();
        graphics().fill(left, top, right, bottom, color);
    }

    // No shadow, in both text methods: the default theme is flat. See docs/DESIGN.md#default-theme. The String
    // overload of drawString would draw with the default font, so this shapes the text the way Font.drawInternal does.
    @Override
    public void text(String text, int x, int y, int color) {
        flushLines();
        formatted.set(font.isBidirectional() ? font.bidirectionalShaping(text) : text);
        graphics().drawString(font, formatted, x, y, color, false);
    }

    @Override
    public void plainText(String text, int start, int end, int x, int y, int color) {
        flushLines();
        range.set(text, start, end);
        graphics().drawString(font, range, x, y, color, false);
    }

    // GuiGraphics.blitSprite leaves blending to the caller, as vanilla widgets do.
    @Override
    public void sprite(ResourceLocation sprite, int x, int y, int width, int height, int color) {
        flushLines();
        GuiGraphics target = graphics();
        target.setColor(
                FastColor.ARGB32.red(color) / 255f,
                FastColor.ARGB32.green(color) / 255f,
                FastColor.ARGB32.blue(color) / 255f,
                FastColor.ARGB32.alpha(color) / 255f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        target.blitSprite(sprite, x, y, width, height);
        RenderSystem.disableBlend();
        target.setColor(1, 1, 1, 1);
    }

    // GuiGraphics nine-slices only by the sprite's .mcmeta, so this draws the nine quads itself, the way
    // GuiGraphics.innerBlit draws one.
    @Override
    public void nineSlice(ResourceLocation id, int x, int y, int width, int height, int border) {
        flushLines();
        TextureAtlasSprite sprite = Minecraft.getInstance().getGuiSprites().getSprite(id);
        float borderU =
                (sprite.getU1() - sprite.getU0()) * border / sprite.contents().width();
        float borderV =
                (sprite.getV1() - sprite.getV0()) * border / sprite.contents().height();
        slice(sliceX, x, x + width, border);
        slice(sliceY, y, y + height, border);
        slice(sliceU, sprite.getU0(), sprite.getU1(), borderU);
        slice(sliceV, sprite.getV0(), sprite.getV1(), borderV);
        BufferBuilder buffer =
                Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        addSlices(buffer, graphics().pose().last(), sliceX, sliceY, sliceU, sliceV);
        RenderSystem.setShaderTexture(0, sprite.atlasLocation());
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.disableBlend();
    }

    static void slice(float[] edges, float start, float end, float border) {
        edges[0] = start;
        edges[1] = start + border;
        edges[2] = end - border;
        edges[3] = end;
    }

    // The vertex order of GuiGraphics.innerBlit.
    static void addSlices(VertexConsumer buffer, PoseStack.Pose pose, float[] x, float[] y, float[] u, float[] v) {
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                buffer.addVertex(pose, x[column], y[row], 0).setUv(u[column], v[row]);
                buffer.addVertex(pose, x[column], y[row + 1], 0).setUv(u[column], v[row + 1]);
                buffer.addVertex(pose, x[column + 1], y[row + 1], 0).setUv(u[column + 1], v[row + 1]);
                buffer.addVertex(pose, x[column + 1], y[row], 0).setUv(u[column + 1], v[row]);
            }
        }
    }

    @Override
    public void item(ItemStack stack, int x, int y) {
        flushLines();
        graphics().renderItem(stack, x, y);
    }

    // This overload is the one Ponder and NeoForge's RenderTooltipEvent hook. See docs/COMPAT.md#hold-to-ponder.
    @Override
    public void itemTooltip(ItemStack stack, int mouseX, int mouseY) {
        flushLines();
        graphics().renderTooltip(font, stack, mouseX, mouseY);
    }

    // Written into the buffer GuiGraphics.fill uses, which draws it with the next fill or flush.
    @Override
    public void line(float fromX, float fromY, float toX, float toY, int color) {
        GuiGraphics target = graphics();
        VertexConsumer buffer = target.bufferSource().getBuffer(RenderType.gui());
        addLine(buffer, target.pose().last(), fromX, fromY, toX, toY, halfLineWidth, color);
        linesPending = true;
    }

    // A quad halfWidth either side of the line and past each end, in the vertex order of GuiGraphics.fill. It's moved
    // half a screen pixel right and down. Centred on whole coordinates, a horizontal or vertical quad's edges would
    // fall on pixel centres and its pixels would depend on float rounding. Moved, it covers the pixels from one point
    // to the other edge to edge, including both end pixels, as fill(x, y, x2 + 1, y + 1) does at GUI scale 1.
    static void addLine(
            VertexConsumer buffer,
            PoseStack.Pose pose,
            float fromX,
            float fromY,
            float toX,
            float toY,
            float halfWidth,
            int color) {
        float dx = toX - fromX;
        float dy = toY - fromY;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length == 0) {
            return;
        }
        float normalX = -dy / length * halfWidth;
        float normalY = dx / length * halfWidth;
        float capX = dx / length * halfWidth;
        float capY = dy / length * halfWidth;
        float startX = fromX + halfWidth - capX;
        float startY = fromY + halfWidth - capY;
        float endX = toX + halfWidth + capX;
        float endY = toY + halfWidth + capY;
        buffer.addVertex(pose, endX + normalX, endY + normalY, 0).setColor(color);
        buffer.addVertex(pose, endX - normalX, endY - normalY, 0).setColor(color);
        buffer.addVertex(pose, startX - normalX, startY - normalY, 0).setColor(color);
        buffer.addVertex(pose, startX + normalX, startY + normalY, 0).setColor(color);
    }

    // GuiGraphics.enableScissor doesn't flush, so pending lines would be clipped to the new area.
    @Override
    public void pushScissor(int left, int top, int right, int bottom) {
        flushLines();
        graphics().enableScissor(left, top, right, bottom);
    }

    @Override
    public void popScissor() {
        flushLines();
        graphics().disableScissor();
    }

    private void flushLines() {
        if (linesPending) {
            graphics().flush();
            linesPending = false;
        }
    }

    private GuiGraphics graphics() {
        if (graphics == null) {
            throw new IllegalStateException("Drew on a canvas outside Screen.render");
        }
        return graphics;
    }

    // A string with its '§' formatting codes applied over the canvas's font, reused for every draw.
    private static final class FormattedText implements FormattedCharSequence {
        private final Style style;
        private String text = "";

        FormattedText(Style style) {
            this.style = style;
        }

        void set(String text) {
            this.text = text;
        }

        @Override
        public boolean accept(FormattedCharSink sink) {
            return StringDecomposer.iterateFormatted(text, style, sink);
        }
    }

    // Part of a string as a FormattedCharSequence, reused for every draw. Like StringDecomposer.iterate, it draws
    // '§' as a character and a lone surrogate as U+FFFD.
    private static final class TextRange implements FormattedCharSequence {
        private static final int REPLACEMENT_CHARACTER = 0xFFFD;

        private final Style style;
        private String text = "";
        private int start;
        private int end;

        TextRange(Style style) {
            this.style = style;
        }

        void set(String text, int start, int end) {
            this.text = text;
            this.start = start;
            this.end = end;
        }

        @Override
        public boolean accept(FormattedCharSink sink) {
            for (int i = start; i < end; ) {
                char c = text.charAt(i);
                int codePoint = c;
                if (Character.isHighSurrogate(c) && i + 1 < end && Character.isLowSurrogate(text.charAt(i + 1))) {
                    codePoint = Character.toCodePoint(c, text.charAt(i + 1));
                } else if (Character.isSurrogate(c)) {
                    codePoint = REPLACEMENT_CHARACTER;
                }
                if (!sink.accept(i, style, codePoint)) {
                    return false;
                }
                i += Character.isSupplementaryCodePoint(codePoint) ? 2 : 1;
            }
            return true;
        }
    }
}
