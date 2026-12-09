package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.client.render.QuestCanvas;
import java.util.function.IntConsumer;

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
    private final IntConsumer clicked;
    private final Runnable clickSound;
    private final Scroller scroller = new Scroller();
    private final Scrollbar scrollbar = new Scrollbar(scroller);
    private int rowCount;
    private int left;
    private int top;
    private int right;
    private int bottom;

    // clickSound plays before clicked runs, on every row click. See docs/DESIGN.md#sounds-and-toasts.
    public ScrollList(int rowHeight, RowRenderer rows, IntConsumer clicked, Runnable clickSound) {
        this.rowHeight = rowHeight;
        this.rows = rows;
        this.clicked = clicked;
        this.clickSound = clickSound;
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

    // The row under the point, or -1 if no row is there.
    public int rowAt(double x, double y) {
        if (x < left || x >= rowsRight() || y < top || y >= bottom) {
            return -1;
        }
        int row = ((int) y - top + scroller.offset()) / rowHeight;
        return row < rowCount ? row : -1;
    }

    public void render(QuestCanvas canvas) {
        int rowsRight = rowsRight();
        canvas.fill(left, top, right, bottom, PANEL_COLOR);
        canvas.pushScissor(left, top, rowsRight, bottom);
        int end = visibleRowEnd();
        for (int row = firstVisibleRow(); row < end; row++) {
            rows.render(canvas, row, left, top + row * rowHeight - scroller.offset(), rowsRight);
        }
        canvas.popScissor();
        scrollbar.render(canvas);
    }

    private int rowsRight() {
        return scroller.canScroll() ? right - Scrollbar.WIDTH : right;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (mouseX < left || mouseX >= right || mouseY < top || mouseY >= bottom) {
            return false;
        }
        scroller.scrollBy((int) Math.round(-amount * ROWS_PER_WHEEL_STEP * rowHeight));
        return true;
    }

    public boolean mouseClicked(double mouseX, double mouseY) {
        if (scrollbar.mouseClicked(mouseX, mouseY)) {
            return true;
        }
        int row = rowAt(mouseX, mouseY);
        if (row < 0) {
            return false;
        }
        clickSound.run();
        clicked.accept(row);
        return true;
    }

    public boolean mouseDragged(double mouseY) {
        return scrollbar.mouseDragged(mouseY);
    }

    public boolean mouseReleased() {
        return scrollbar.mouseReleased();
    }
}
