package io.github.tjkdev1.customquesting.client.render;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.ObjIntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;

// A grid of item icons drawn into an offscreen target, row by row, as the GUI draws them. Use it on the render thread.
public final class ItemIconSheet implements AutoCloseable {
    private static final int BUFFER_BYTES = 262_144;
    private static final int VANILLA_ICON_SIZE = 16;
    // GuiGraphics draws an item 150 to 250 units toward the viewer, times the icon scale.
    private static final float DEPTH = 1000;

    private final Minecraft minecraft;
    private final int columns;
    private final int iconSize;
    private final TextureTarget target;
    private Buffers buffers = Buffers.allocate();

    public ItemIconSheet(Minecraft minecraft, int columns, int rows, int iconSize) {
        this.minecraft = minecraft;
        this.columns = columns;
        this.iconSize = iconSize;
        target = new TextureTarget(columns * iconSize, rows * iconSize, true, Minecraft.ON_OSX);
        target.setClearColor(0, 0, 0, 0);
        target.clear(Minecraft.ON_OSX);
    }

    // Draws stacks into their cells, starting at first, until System.nanoTime() passes deadline, and returns how many
    // it drew. A stack that throws goes to failed with its index, and the next one draws as usual.
    public int draw(List<ItemStack> stacks, int first, long deadline, ObjIntConsumer<RuntimeException> failed) {
        int next = first;
        target.bindWrite(true);
        RenderSystem.backupProjectionMatrix();
        // An orthographic projection of the target, with z toward the viewer as in the GUI. Built with PoseStack
        // because
        // common can't use JOML. The model view stays as GameRenderer leaves it between frames: the identity.
        var projection = new PoseStack();
        projection.translate(-1, 1, 0);
        projection.scale(2f / target.width, -2f / target.height, -1f / DEPTH);
        RenderSystem.setProjectionMatrix(projection.last().pose(), VertexSorting.ORTHOGRAPHIC_Z);
        try {
            while (next < stacks.size() && (next == first || System.nanoTime() < deadline)) {
                drawOne(stacks.get(next), next, failed);
                next++;
            }
        } finally {
            RenderSystem.restoreProjectionMatrix();
            target.unbindWrite();
        }
        return next - first;
    }

    private void drawOne(ItemStack stack, int index, ObjIntConsumer<RuntimeException> failed) {
        Lighting.setupFor3DItems();
        var graphics = new GuiGraphics(minecraft, buffers.source());
        float scale = (float) iconSize / VANILLA_ICON_SIZE;
        // Uniform, because PoseStack bends the normals of a non-uniform scale, which changes the shading.
        graphics.pose().scale(scale, scale, scale);
        try {
            graphics.renderFakeItem(stack, index % columns * VANILLA_ICON_SIZE, index / columns * VANILLA_ICON_SIZE);
        } catch (RuntimeException e) {
            // The failed render can leave a half-built mesh in the buffers, so it gets new ones.
            buffers.close();
            buffers = Buffers.allocate();
            failed.accept(e, index);
        }
    }

    // The pixels top row first, as RGBA. The caller closes the image. Screenshot.takeScreenshot reads a target the same
    // way, but makes every pixel opaque.
    public NativeImage download() {
        var image = new NativeImage(target.width, target.height, false);
        RenderSystem.bindTexture(target.getColorTextureId());
        image.downloadTexture(0, false);
        image.flipY();
        return image;
    }

    @Override
    public void close() {
        target.destroyBuffers();
        buffers.close();
    }

    // The glint draws into a second buffer while the item's is still open, so each glint type needs a buffer of its
    // own, as in RenderBuffers. Everything else shares one.
    private record Buffers(
            ByteBufferBuilder shared, List<ByteBufferBuilder> glints, MultiBufferSource.BufferSource source) {
        static Buffers allocate() {
            var shared = new ByteBufferBuilder(BUFFER_BYTES);
            var fixed = new LinkedHashMap<RenderType, ByteBufferBuilder>();
            for (RenderType type : List.of(
                    RenderType.armorEntityGlint(),
                    RenderType.glint(),
                    RenderType.glintTranslucent(),
                    RenderType.entityGlint(),
                    RenderType.entityGlintDirect())) {
                fixed.put(type, new ByteBufferBuilder(type.bufferSize()));
            }
            return new Buffers(
                    shared, List.copyOf(fixed.values()), MultiBufferSource.immediateWithBuffers(fixed, shared));
        }

        void close() {
            shared.close();
            glints.forEach(ByteBufferBuilder::close);
        }
    }
}
