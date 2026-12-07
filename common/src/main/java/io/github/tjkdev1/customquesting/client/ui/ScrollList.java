package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.client.render.QuestCanvas;

// A list of equal-height rows that draws only the rows inside its bounds, so its cost per frame doesn't depend on the
// row count.
public final class ScrollList {
    private static final int PANEL_COLOR = 0xC0101418;
    private static final int TRACK_COLOR = 0x40FFFFFF;
    private static final int THUMB_COLOR = 0xA0FFFFFF;
    private static final int SCROLLBAR_WIDTH = 4;
    private static final int ROWS_PER_WHEEL_STEP = 3;
    private static final int NOT_DRAGGING = -1;

    @FunctionalInterface
    public interface RowRenderer {
        void render(QuestCanvas canvas, int row, int left, int top, int right);
    }

    private final int rowHeight;
    private final RowRenderer rows;
    private final Scroller scroller = new Scroller();
    private int rowCount;
    private int left;
    private int top;
    private int right;
    private int bottom;
    // Distance from the thumb's top to the mouse while the thumb is dragged.
    private int thumbGrab = NOT_DRAGGING;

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
        int rowsRight = scroller.canScroll() ? right - SCROLLBAR_WIDTH : right;
        canvas.fill(left, top, right, bottom, PANEL_COLOR);
        canvas.pushScissor(left, top, rowsRight, bottom);
        int end = visibleRowEnd();
        for (int row = firstVisibleRow(); row < end; row++) {
            rows.render(canvas, row, left, top + row * rowHeight - scroller.offset(), rowsRight);
        }
        canvas.popScissor();
        if (scroller.canScroll()) {
            int thumbTop = top + scroller.thumbTop(bottom - top);
            canvas.fill(rowsRight, top, right, bottom, TRACK_COLOR);
            canvas.fill(rowsRight, thumbTop, right, thumbTop + scroller.thumbHeight(bottom - top), THUMB_COLOR);
        }
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (!contains(mouseX, mouseY)) {
            return false;
        }
        scroller.scrollBy((int) Math.round(-amount * ROWS_PER_WHEEL_STEP * rowHeight));
        return true;
    }

    // A press on the track moves the thumb's middle to the mouse, then drags it like a press on the thumb.
    public boolean mouseClicked(double mouseX, double mouseY) {
        if (!scroller.canScroll() || !contains(mouseX, mouseY) || mouseX < right - SCROLLBAR_WIDTH) {
            return false;
        }
        int trackHeight = bottom - top;
        int y = (int) mouseY - top;
        int thumbTop = scroller.thumbTop(trackHeight);
        int thumbHeight = scroller.thumbHeight(trackHeight);
        if (y < thumbTop || y >= thumbTop + thumbHeight) {
            scroller.moveThumb(trackHeight, y - thumbHeight / 2);
            thumbTop = scroller.thumbTop(trackHeight);
        }
        thumbGrab = y - thumbTop;
        return true;
    }

    public boolean mouseDragged(double mouseY) {
        if (thumbGrab == NOT_DRAGGING) {
            return false;
        }
        scroller.moveThumb(bottom - top, (int) mouseY - top - thumbGrab);
        return true;
    }

    public boolean mouseReleased() {
        boolean dragging = thumbGrab != NOT_DRAGGING;
        thumbGrab = NOT_DRAGGING;
        return dragging;
    }

    private boolean contains(double x, double y) {
        return x >= left && x < right && y >= top && y < bottom;
    }
}
