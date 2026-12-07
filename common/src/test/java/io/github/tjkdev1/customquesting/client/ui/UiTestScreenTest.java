package io.github.tjkdev1.customquesting.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tjkdev1.customquesting.client.render.RecordingCanvas;
import java.util.List;
import org.junit.jupiter.api.Test;

class UiTestScreenTest {
    private static final int TEXT = 0xFFE0E0E0;
    private static final int STRIPE = 0x20FFFFFF;
    private static final int THUMB = 0xA0FFFFFF;

    private final UiTestScreen screen = new UiTestScreen();

    UiTestScreenTest() {
        screen.width = 427;
        screen.height = 240;
        screen.init();
    }

    // The list is 208 pixels tall: 18 rows of 12 pixels, 9 of them striped. Around them are the panel, the scissor
    // push and pop, the scrollbar track and thumb, and the screen's two header lines.
    @Test
    void tenThousandRowListDrawsOnlyVisibleRows() {
        RecordingCanvas canvas = render();

        assertEquals(34, canvas.calls().size());
        List<RecordingCanvas.Text> texts = canvas.texts();
        assertEquals(20, texts.size());
        assertEquals(new RecordingCanvas.Text("1", 12, 26, TEXT), texts.get(0));
        assertEquals(
                new RecordingCanvas.Fill(8, 36, 205, 48, STRIPE), canvas.calls().get(3));
        assertEquals(new RecordingCanvas.Text("18", 12, 230, TEXT), texts.get(17));
    }

    @Test
    void wheelOverTheListScrollsIt() {
        assertTrue(screen.mouseScrolled(20, 100, 0, -1));

        RecordingCanvas canvas = render();
        assertEquals(
                new RecordingCanvas.Fill(8, 24, 205, 36, STRIPE), canvas.calls().get(2));
        assertEquals(new RecordingCanvas.Text("4", 12, 26, TEXT), canvas.texts().get(0));
    }

    @Test
    void mouseOutsideTheListIsNotHandled() {
        assertFalse(screen.mouseScrolled(300, 100, 0, -1));
        assertFalse(screen.mouseClicked(300, 100, 0));
        assertFalse(screen.mouseDragged(300, 100, 0, 0, 10));
        assertFalse(screen.mouseReleased(300, 100, 0));
    }

    @Test
    void scrollbarFollowsPressAndDragUntilRelease() {
        assertTrue(screen.mouseClicked(207, 128, 0));
        assertEquals(new RecordingCanvas.Fill(205, 124, 209, 132, THUMB), thumb());

        assertTrue(screen.mouseDragged(207, 228, 0, 0, 100));
        assertEquals(new RecordingCanvas.Fill(205, 224, 209, 232, THUMB), thumb());

        assertTrue(screen.mouseReleased(207, 228, 0));
        assertFalse(screen.mouseDragged(207, 28, 0, 0, -200));
        assertEquals(new RecordingCanvas.Fill(205, 224, 209, 232, THUMB), thumb());
    }

    private RecordingCanvas.Call thumb() {
        RecordingCanvas canvas = render();
        return canvas.calls().get(canvas.calls().size() - 3);
    }

    private RecordingCanvas render() {
        RecordingCanvas canvas = new RecordingCanvas();
        screen.render(canvas, 0, 0);
        return canvas;
    }
}
