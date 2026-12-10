package io.github.tjkdev1.customquesting.client.editor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ItemAtlasProgressTest {
    @Test
    void drawingInSlicesFinishesTheImageOnlyAtItsLastIcon() {
        var progress = new ItemAtlasProgress(10);

        assertFalse(progress.advance(4));
        assertEquals(0, progress.imageStart());
        assertEquals(4, progress.nextCell());
        assertFalse(progress.isDone());
        assertTrue(progress.advance(6));
        assertTrue(progress.isDone());
    }

    @Test
    void aSecondImageStartsAfter4096IconsAndHoldsTheRest() {
        var progress = new ItemAtlasProgress(5000);

        assertEquals(4096, progress.imageSize());
        assertTrue(progress.advance(4096));
        assertFalse(progress.isDone());
        assertEquals(4096, progress.imageStart());
        assertEquals(0, progress.nextCell());
        assertEquals(904, progress.imageSize());
        assertFalse(progress.advance(900));
        assertEquals(900, progress.nextCell());
        assertTrue(progress.advance(4));
        assertTrue(progress.isDone());
    }

    @Test
    void placeholdersBelongToTheImageThatFailed() {
        var progress = new ItemAtlasProgress(4097);
        progress.fail(3);
        progress.fail(4095);
        progress.advance(4096);

        assertArrayEquals(new int[] {3, 4095}, progress.takePlaceholders());
        progress.advance(1);
        assertArrayEquals(new int[0], progress.takePlaceholders());
    }
}
