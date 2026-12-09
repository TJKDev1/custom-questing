package io.github.tjkdev1.customquesting.client.editor;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;

// Which icon an item atlas export draws next, and which cells of the current image failed. ItemAtlasExport makes the GL
// calls; this keeps the paging apart so it can be tested.
final class ItemAtlasProgress {
    private final int total;
    private final IntList failedCells = new IntArrayList();
    private int next;

    ItemAtlasProgress(int total) {
        this.total = total;
    }

    int imageStart() {
        return next - next % ItemAtlasExport.ICONS_PER_IMAGE;
    }

    int imageSize() {
        return Math.min(ItemAtlasExport.ICONS_PER_IMAGE, total - imageStart());
    }

    int nextCell() {
        return next - imageStart();
    }

    void fail(int cell) {
        failedCells.add(cell);
    }

    // Moves past the icons drawn in this slice and returns whether that finished the current image.
    boolean advance(int drawn) {
        int end = imageStart() + imageSize();
        next += drawn;
        return next == end;
    }

    // The failed cells of the image that the last advance finished. The next image starts with none.
    int[] takePlaceholders() {
        int[] cells = failedCells.toIntArray();
        failedCells.clear();
        return cells;
    }

    boolean isDone() {
        return next == total;
    }
}
