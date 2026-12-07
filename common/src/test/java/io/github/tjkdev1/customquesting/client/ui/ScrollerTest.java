package io.github.tjkdev1.customquesting.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScrollerTest {
    private final Scroller scroller = new Scroller();

    @Test
    void offsetStaysBetweenTopAndLastFullViewport() {
        scroller.resize(100, 1000);

        scroller.scrollBy(-5);
        assertEquals(0, scroller.offset());
        scroller.scrollBy(250);
        assertEquals(250, scroller.offset());
        scroller.scrollTo(5000);
        assertEquals(900, scroller.offset());
    }

    @Test
    void shrinkingContentPullsOffsetBack() {
        scroller.resize(100, 1000);
        scroller.scrollTo(900);

        scroller.resize(100, 400);

        assertEquals(300, scroller.offset());
    }

    @Test
    void contentThatFitsDoesNotScroll() {
        scroller.resize(100, 100);
        scroller.scrollBy(10);

        assertFalse(scroller.canScroll());
        assertEquals(0, scroller.offset());
        assertEquals(100, scroller.thumbHeight(100));
        assertEquals(0, scroller.thumbTop(100));
    }

    @Test
    void thumbIsProportionalToTheVisibleShare() {
        scroller.resize(100, 400);

        assertTrue(scroller.canScroll());
        assertEquals(25, scroller.thumbHeight(100));
        scroller.scrollTo(300);
        assertEquals(75, scroller.thumbTop(100));
        scroller.scrollTo(150);
        assertEquals(37, scroller.thumbTop(100));
    }

    @Test
    void thumbOfVeryTallContentKeepsAMinimumHeight() {
        scroller.resize(200, 120_000);

        assertEquals(8, scroller.thumbHeight(200));
        assertEquals(6, scroller.thumbHeight(6));
    }

    @Test
    void movingTheThumbScrollsTheContentInProportion() {
        scroller.resize(100, 400);

        scroller.moveThumb(100, 75);
        assertEquals(300, scroller.offset());
        scroller.moveThumb(100, 37);
        assertEquals(148, scroller.offset());
        scroller.moveThumb(100, -10);
        assertEquals(0, scroller.offset());
    }

    @Test
    void movingTheThumbOfAFullTrackDoesNothing() {
        scroller.resize(100, 104);
        scroller.scrollTo(3);

        scroller.moveThumb(4, 2);

        assertEquals(3, scroller.offset());
        assertEquals(0, scroller.thumbTop(4));
    }

    @Test
    void revealScrollsAsLittleAsNeeded() {
        scroller.resize(100, 1000);
        scroller.scrollTo(300);

        scroller.reveal(350, 380);
        assertEquals(300, scroller.offset());
        scroller.reveal(390, 420);
        assertEquals(320, scroller.offset());
        scroller.reveal(310, 330);
        assertEquals(310, scroller.offset());
        scroller.reveal(310, 410);
        assertEquals(310, scroller.offset());
    }
}
