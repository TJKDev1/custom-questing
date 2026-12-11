package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.client.render.QuestCanvas;

// A vertical scrollbar for a Scroller. A press on the track moves the thumb's middle to the mouse, then drags it like a
// press on the thumb.
public final class Scrollbar {
    public static final int WIDTH = 4;
    private static final int TRACK_COLOR = 0x40FFFFFF;
    private static final int THUMB_COLOR = 0xA0FFFFFF;
    private static final int NOT_DRAGGING = -1;

    private final Scroller scroller;
    private int left;
    private int top;
    private int bottom;
    // Distance from the thumb's top to the mouse while the thumb is dragged.
    private int thumbGrab = NOT_DRAGGING;

    public Scrollbar(Scroller scroller) {
        this.scroller = scroller;
    }

    public void setBounds(int left, int top, int bottom) {
        this.left = left;
        this.top = top;
        this.bottom = bottom;
    }

    public void render(QuestCanvas canvas) {
        if (scroller.canScroll()) {
            int thumbTop = top + scroller.thumbTop(bottom - top);
            canvas.fill(left, top, left + WIDTH, bottom, TRACK_COLOR);
            canvas.fill(left, thumbTop, left + WIDTH, thumbTop + scroller.thumbHeight(bottom - top), THUMB_COLOR);
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY) {
        if (!scroller.canScroll() || mouseX < left || mouseX >= left + WIDTH || mouseY < top || mouseY >= bottom) {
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
}
