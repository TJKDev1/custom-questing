package io.github.tjkdev1.customquesting.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tjkdev1.customquesting.client.render.RecordingCanvas;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

// The list sits at y 10 to 210: 200 pixels, which show 17 rows of 12 pixels, the last one cut off.
class ScrollListTest {
    private static final int ROW_HEIGHT = 12;
    private static final int TOP = 10;
    private static final int BOTTOM = 210;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int THUMB = 0xA0FFFFFF;

    private final List<String> clicks = new ArrayList<>();
    private final ScrollList list = new ScrollList(
            ROW_HEIGHT,
            (canvas, row, left, top, right) -> canvas.text("row " + row, left, top, WHITE),
            () -> clicks.add("click"));

    ScrollListTest() {
        list.setBounds(0, TOP, 100, BOTTOM);
        list.setRowCount(10_000);
    }

    @Test
    void drawsOnlyTheRowsInsideTheBounds() {
        RecordingCanvas canvas = render();

        assertEquals(rows(0, 17), drawnRows(canvas));
        assertEquals(
                new RecordingCanvas.Fill(0, TOP, 100, BOTTOM, 0xC0101418),
                canvas.calls().get(0));
        assertEquals(
                new RecordingCanvas.PushScissor(0, TOP, 96, BOTTOM),
                canvas.calls().get(1));
        assertEquals(
                new RecordingCanvas.Text("row 16", 0, 202, WHITE),
                canvas.texts().get(16));
        assertInstanceOf(RecordingCanvas.PopScissor.class, canvas.calls().get(19));
        assertEquals(
                new RecordingCanvas.Fill(96, TOP, 100, BOTTOM, 0x40FFFFFF),
                canvas.calls().get(20));
        assertEquals(
                new RecordingCanvas.Fill(96, TOP, 100, TOP + 8, THUMB),
                canvas.calls().get(21));
        assertEquals(22, canvas.calls().size());
    }

    @Test
    void drawCallsDoNotDependOnTheRowCount() {
        int tenThousand = render().calls().size();
        list.setRowCount(1_000_000);

        assertEquals(tenThousand, render().calls().size());
    }

    @Test
    void wheelScrollsThreeRowsPerStep() {
        assertTrue(list.mouseScrolled(0, TOP, -1));

        RecordingCanvas canvas = render();
        assertEquals(rows(3, 20), drawnRows(canvas));
        assertEquals(
                new RecordingCanvas.Text("row 3", 0, TOP, WHITE), canvas.texts().get(0));
        assertEquals(3, list.firstVisibleRow());
        assertEquals(20, list.visibleRowEnd());
    }

    @Test
    void wheelOutsideTheBoundsIsIgnored() {
        assertFalse(list.mouseScrolled(-1, 50, -1));
        assertFalse(list.mouseScrolled(100, 50, -1));
        assertFalse(list.mouseScrolled(50, TOP - 1, -1));
        assertFalse(list.mouseScrolled(50, BOTTOM, -1));

        assertEquals(0, list.firstVisibleRow());
    }

    @Test
    void scrollingToTheEndDrawsTheLastRowAtTheBottom() {
        list.mouseScrolled(50, 50, -1_000_000);

        RecordingCanvas canvas = render();
        assertEquals(rows(9983, 10_000), drawnRows(canvas));
        assertEquals(
                new RecordingCanvas.Text("row 9999", 0, BOTTOM - ROW_HEIGHT, WHITE),
                canvas.texts().get(16));
        assertEquals(new RecordingCanvas.Fill(96, BOTTOM - 8, 100, BOTTOM, THUMB), thumb());
    }

    @Test
    void changingTheRowCountKeepsTheViewportHeight() {
        list.setRowCount(20);
        list.mouseScrolled(50, 50, -10);

        assertEquals(3, list.firstVisibleRow());
        assertEquals(20, list.visibleRowEnd());
    }

    @Test
    void pressOnTheTrackCentersTheThumbThenDragsIt() {
        assertTrue(list.mouseClicked(98, TOP + 100));
        assertEquals(59_900 / ROW_HEIGHT, list.firstVisibleRow());
        assertEquals(new RecordingCanvas.Fill(96, TOP + 96, 100, TOP + 104, THUMB), thumb());

        assertTrue(list.mouseDragged(BOTTOM - 4));
        assertEquals(9983, list.firstVisibleRow());

        assertTrue(list.mouseReleased());
        assertFalse(list.mouseDragged(TOP));
        assertEquals(9983, list.firstVisibleRow());
        assertFalse(list.mouseReleased());
    }

    @Test
    void pressOnTheThumbDragsItFromWhereItWasGrabbed() {
        assertTrue(list.mouseClicked(96, TOP + 7));
        assertEquals(0, list.firstVisibleRow());

        list.mouseDragged(TOP + 7);
        assertEquals(0, list.firstVisibleRow());
        list.mouseDragged(TOP + 103);
        assertEquals(59_900 / ROW_HEIGHT, list.firstVisibleRow());
    }

    @Test
    void pressJustBelowTheThumbMovesIt() {
        assertTrue(list.mouseClicked(99, TOP + 8));

        assertEquals(2496 / ROW_HEIGHT, list.firstVisibleRow());
    }

    @Test
    void newBoundsChangeHowManyRowsFit() {
        list.setBounds(0, TOP, 100, TOP + 120);
        list.mouseScrolled(50, 50, -1_000_000);

        assertEquals(9990, list.firstVisibleRow());
    }

    @Test
    void thumbIsAsTallAsTheShareOfRowsShown() {
        list.setRowCount(20);

        assertEquals(new RecordingCanvas.Fill(96, TOP, 100, TOP + 166, THUMB), thumb());
    }

    @Test
    void pressOnTheTopEdgeOfTheThumbDoesNotMoveIt() {
        assertTrue(list.mouseClicked(98, TOP));
        assertEquals(0, list.firstVisibleRow());
        list.mouseReleased();
        list.mouseClicked(98, TOP + 100);
        list.mouseReleased();

        assertTrue(list.mouseClicked(98, TOP + 96));
        assertEquals(59_900 / ROW_HEIGHT, list.firstVisibleRow());
    }

    @Test
    void pressOnTheScrollbarPlaysNoSound() {
        list.mouseClicked(98, TOP + 100);
        list.mouseReleased();

        assertEquals(List.of(), clicks);
    }

    @Test
    void pressOnARowPlaysTheClickSoundAfterScrolling() {
        assertTrue(list.mouseClicked(95, TOP + 2 * ROW_HEIGHT));
        list.mouseScrolled(50, 50, -1);
        assertTrue(list.mouseClicked(0, TOP));

        assertEquals(2, clicks.size());
    }

    @Test
    void pressBelowTheLastRowPlaysNothing() {
        list.setRowCount(5);

        assertFalse(list.mouseClicked(50, TOP + 5 * ROW_HEIGHT));
        assertTrue(list.mouseClicked(99, TOP + 5 * ROW_HEIGHT - 1));
        assertEquals(1, clicks.size());
    }

    @Test
    void pressOutsideTheListIsNotHandled() {
        assertFalse(list.mouseClicked(-1, 100));
        assertFalse(list.mouseClicked(100, 100));
        assertFalse(list.mouseClicked(98, BOTTOM));
        assertFalse(list.mouseClicked(98, TOP - 1));
        assertFalse(list.mouseDragged(100));
        assertEquals(List.of(), clicks);
    }

    @Test
    void rowsThatFitHaveNoScrollbar() {
        list.setRowCount(5);

        RecordingCanvas canvas = render();
        assertEquals(rows(0, 5), drawnRows(canvas));
        assertEquals(
                new RecordingCanvas.PushScissor(0, TOP, 100, BOTTOM),
                canvas.calls().get(1));
        assertEquals(8, canvas.calls().size());
        assertFalse(list.mouseClicked(98, 100));
    }

    @Test
    void rowAtCountsTheScrollOffset() {
        assertEquals(0, list.rowAt(0, TOP));
        assertEquals(1, list.rowAt(95, TOP + ROW_HEIGHT));

        list.mouseScrolled(50, 50, -1);

        assertEquals(3, list.rowAt(50, TOP));
    }

    @Test
    void rowAtIsMinusOneOffTheRows() {
        assertEquals(-1, list.rowAt(96, 50));
        assertEquals(-1, list.rowAt(-1, 50));
        assertEquals(-1, list.rowAt(50, TOP - 1));
        assertEquals(-1, list.rowAt(50, BOTTOM));

        list.setRowCount(5);

        assertEquals(4, list.rowAt(99, TOP + 5 * ROW_HEIGHT - 1));
        assertEquals(-1, list.rowAt(50, TOP + 5 * ROW_HEIGHT));
    }

    private RecordingCanvas.Call thumb() {
        RecordingCanvas canvas = render();
        return canvas.calls().get(canvas.calls().size() - 1);
    }

    private RecordingCanvas render() {
        RecordingCanvas canvas = new RecordingCanvas();
        list.render(canvas);
        return canvas;
    }

    private static List<String> drawnRows(RecordingCanvas canvas) {
        return canvas.texts().stream().map(RecordingCanvas.Text::text).toList();
    }

    private static List<String> rows(int start, int end) {
        return IntStream.range(start, end).mapToObj(row -> "row " + row).toList();
    }
}
