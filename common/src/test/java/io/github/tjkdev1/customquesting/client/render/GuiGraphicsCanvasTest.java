package io.github.tjkdev1.customquesting.client.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class GuiGraphicsCanvasTest {
    private static final float DELTA = 1e-5f;
    private static final int COLOR = 0xFF102030;

    private final VertexRecorder buffer = new VertexRecorder();
    private final PoseStack.Pose pose = new PoseStack().last();

    // At GUI scale 2 a screen pixel is half a GUI pixel. The quad covers screen pixels x 0 to 20 and y 10 to 11 edge to
    // edge, so it holds the centres of 21 pixels in one row, ends included.
    @Test
    void horizontalLineCoversOneScreenPixelRow() {
        GuiGraphicsCanvas.addLine(buffer, pose, 0, 5, 10, 5, 0.25f, COLOR);

        assertEquals(4, buffer.vertices.size());
        assertPosition(0, 10.5f, 5.5f);
        assertPosition(1, 10.5f, 5);
        assertPosition(2, 0, 5);
        assertPosition(3, 0, 5.5f);
        for (Vertex vertex : buffer.vertices) {
            assertEquals(COLOR, vertex.color);
        }
    }

    // The 3-4-5 triangle makes the normal (-0.4, 0.3) and the cap (0.3, 0.4) at half a pixel; the move adds 0.5.
    @Test
    void diagonalLineIsWidenedAcrossItsDirection() {
        GuiGraphicsCanvas.addLine(buffer, pose, 0, 0, 3, 4, 0.5f, COLOR);

        assertPosition(0, 3.4f, 5.2f);
        assertPosition(1, 4.2f, 4.6f);
        assertPosition(2, 0.6f, -0.2f);
        assertPosition(3, -0.2f, 0.4f);
    }

    @Test
    void zeroLengthLineAddsNoVertices() {
        GuiGraphicsCanvas.addLine(buffer, pose, 4, 4, 4, 4, 0.5f, COLOR);

        assertEquals(0, buffer.vertices.size());
    }

    @Test
    void sliceEdgesAreTheBorderInsideEachEnd() {
        float[] edges = new float[4];

        GuiGraphicsCanvas.slice(edges, 10, 110, 3);

        assertArrayEquals(new float[] {10, 13, 107, 110}, edges);
    }

    @Test
    void nineSliceKeepsCornersAndStretchesTheMiddle() {
        float[] x = {10, 13, 107, 110};
        float[] y = {20, 23, 57, 60};
        float[] u = {0.5f, 0.51f, 0.59f, 0.6f};
        float[] v = {0.1f, 0.11f, 0.19f, 0.2f};

        GuiGraphicsCanvas.addSlices(buffer, pose, x, y, u, v);

        assertEquals(36, buffer.vertices.size());
        assertVertex(0, 10, 20, 0.5f, 0.1f);
        assertVertex(1, 10, 23, 0.5f, 0.11f);
        assertVertex(2, 13, 23, 0.51f, 0.11f);
        assertVertex(3, 13, 20, 0.51f, 0.1f);
        assertVertex(16, 13, 23, 0.51f, 0.11f);
        assertVertex(18, 107, 57, 0.59f, 0.19f);
        assertVertex(34, 110, 60, 0.6f, 0.2f);
    }

    private void assertPosition(int index, float x, float y) {
        Vertex vertex = buffer.vertices.get(index);
        assertEquals(x, vertex.x, DELTA);
        assertEquals(y, vertex.y, DELTA);
    }

    private void assertVertex(int index, float x, float y, float u, float v) {
        assertPosition(index, x, y);
        Vertex vertex = buffer.vertices.get(index);
        assertEquals(u, vertex.u, DELTA);
        assertEquals(v, vertex.v, DELTA);
    }

    private static final class Vertex {
        private final float x;
        private final float y;
        private float u;
        private float v;
        private int color;

        private Vertex(float x, float y) {
            this.x = x;
            this.y = y;
        }
    }

    private static final class VertexRecorder implements VertexConsumer {
        private final List<Vertex> vertices = new ArrayList<>();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            vertices.add(new Vertex(x, y));
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            last().color = alpha << 24 | red << 16 | green << 8 | blue;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            last().u = u;
            last().v = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            throw new UnsupportedOperationException("GUI vertices have no overlay coordinates");
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            throw new UnsupportedOperationException("GUI vertices have no light coordinates");
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            throw new UnsupportedOperationException("GUI vertices have no normals");
        }

        private Vertex last() {
            return vertices.get(vertices.size() - 1);
        }
    }
}
