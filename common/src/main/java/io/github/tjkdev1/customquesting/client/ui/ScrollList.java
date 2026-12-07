package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.client.render.QuestCanvas;

// A list of equal-height rows that draws only the rows inside its bounds, so its cost per frame doesn't depend on the
// row count.
public final class ScrollList {
    private static final int PANEL_COLOR = 0xC0101418;
    private static final int ROWS_PER_WHEEL_STEP = 3;

    @FunctionalInterface
    public interface RowRenderer {
        void render(QuestCanvas canvas, int row, int left, int top, int right);
    }

    private final int rowHeight;
    private final RowRenderer rows;
    private final Scroller scroller = new Scroller();
    private final Scrollbar scrollbar = new Scrollbar(scroller);
    private int rowCount;
    private int left;
    private int top;
    private int right;
    private int bottom;

    public ScrollList(int rowHeight, RowRenderer rows) {
        this.rowHeight = rowHeight;
        this.rows = rows;
    }

    public void setBounds(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        scroller.resize(bottom - top, rowCount * rowHeight);
        scrollbar.setBounds(right - Scrollbar.WIDTH, top, bottom);
    }

    public void setRowCount(int rowCount) {
        this.rowCount = rowCount;
        scroller.resize(bottom - top, rowCount * rowHeight);
    }

    public int firstVisibleRow() {
        return scroller.offset() / rowHeight;
    }

    public int visibleRowEnd() {
        return Math.min(rowCount, Math.ceilDiv(scroller.offset() + bottom - top, rowHeight));
    }

    public void render(QuestCanvas canvas) {
        int rowsRight = scroller.canScroll() ? right - Scrollbar.WIDTH : right;
        canvas.fill(left, top, right, bottom, PANEL_COLOR);
        canvas.pushScissor(left, top, rowsRight, bottom);
        int end = visibleRowEnd();
        for (int row = firstVisibleRow(); row < end; row++) {
            rows.render(canvas, row, left, top + row * rowHeight - scroller.offset(), rowsRight);
        }
        canvas.popScissor();
        scrollbar.render(canvas);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (mouseX < left || mouseX >= right || mouseY < top || mouseY >= bottom) {
            return false;
        }
        scroller.scrollBy((int) Math.round(-amount * ROWS_PER_WHEEL_STEP * rowHeight));
        return true;
    }

    public boolean mouseClicked(double mouseX, double mouseY) {
        return scrollbar.mouseClicked(mouseX, mouseY);
    }

    public boolean mouseDragged(double mouseY) {
        return scrollbar.mouseDragged(mouseY);
    }

    public boolean mouseReleased() {
        return scrollbar.mouseReleased();
    }
}
