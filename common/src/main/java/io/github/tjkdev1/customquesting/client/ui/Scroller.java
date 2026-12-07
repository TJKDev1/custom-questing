package io.github.tjkdev1.customquesting.client.ui;

// The scroll position of a viewport over taller content, and the scrollbar that shows it. All values are GUI pixels.
public final class Scroller {
    // Content can be hundreds of thousands of pixels tall, which would shrink the thumb below one pixel.
    private static final int MIN_THUMB_HEIGHT = 8;

    private int viewportHeight;
    private int contentHeight;
    private int offset;

    public void resize(int viewportHeight, int contentHeight) {
        this.viewportHeight = viewportHeight;
        this.contentHeight = contentHeight;
        scrollTo(offset);
    }

    public int offset() {
        return offset;
    }

    public int maxOffset() {
        return Math.max(0, contentHeight - viewportHeight);
    }

    public boolean canScroll() {
        return contentHeight > viewportHeight;
    }

    public void scrollTo(int offset) {
        this.offset = Math.clamp(offset, 0, maxOffset());
    }

    public void scrollBy(int delta) {
        scrollTo(offset + delta);
    }

    // Scrolls as little as possible to show the content from top to bottom.
    public void reveal(int top, int bottom) {
        if (top < offset) {
            scrollTo(top);
        } else if (bottom > offset + viewportHeight) {
            scrollTo(bottom - viewportHeight);
        }
    }

    public int thumbHeight(int trackHeight) {
        if (!canScroll()) {
            return trackHeight;
        }
        int proportional = (int) ((long) trackHeight * viewportHeight / contentHeight);
        return Math.min(trackHeight, Math.max(MIN_THUMB_HEIGHT, proportional));
    }

    public int thumbTop(int trackHeight) {
        int travel = trackHeight - thumbHeight(trackHeight);
        if (travel <= 0) {
            return 0;
        }
        return (int) ((long) travel * offset / maxOffset());
    }

    public void moveThumb(int trackHeight, int thumbTop) {
        int travel = trackHeight - thumbHeight(trackHeight);
        if (travel > 0) {
            scrollTo((int) Math.round((double) thumbTop * maxOffset() / travel));
        }
    }
}
