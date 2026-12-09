package io.github.tjkdev1.customquesting.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tjkdev1.customquesting.client.render.RecordingCanvas;
import java.util.List;
import org.junit.jupiter.api.Test;

// The area is 72 by 60 pixels: text runs from x 4 to 64, so "hello world foo" wraps after "hello", and 6 lines of 9
// pixels fit between the 4-pixel paddings.
class TextAreaTest {
    private static final int SHIFT = 1;
    private static final int CTRL = InputConstants.MOD_CONTROL;
    private static final int ALT = 4;
    private static final int TEXT = 0xFFE0E0E0;
    private static final int SELECTION = 0x804078C0;
    private static final int CARET = 0xFFE0E0E0;

    private final MemoryClipboard clipboard = new MemoryClipboard();
    private final TextArea area = new TextArea(TextLayoutTest.WIDTHS, clipboard);
    private long now = 10_000;

    TextAreaTest() {
        area.setBounds(0, 0, 72, 60);
        area.setText("hello world foo");
    }

    @Test
    void unfocusedAreaIgnoresKeysAndCharacters() {
        assertFalse(area.isFocused());
        assertFalse(area.keyPressed(InputConstants.KEY_A, CTRL));
        assertFalse(area.charTyped('a'));
        assertEquals("hello world foo", area.text().text());
    }

    @Test
    void clickFocusesAndPutsTheCaretAtTheNearestEdge() {
        assertTrue(click(4 + 14.9, 5));

        assertTrue(area.isFocused());
        assertEquals(2, area.text().caret());
        now += 1000;
        assertTrue(click(4 + 7, 4 + 9));
        assertEquals(7, area.text().caret());
        now += 1000;
        assertTrue(click(4 + 56, 59));
        assertEquals(15, area.text().caret());
    }

    @Test
    void clickOutsideRemovesFocus() {
        click(10, 10);

        assertFalse(click(72, 10));
        assertFalse(area.isFocused());
        assertFalse(click(10, 60));
        assertFalse(click(-1, 10));
        assertFalse(click(10, -1));
    }

    @Test
    void drawsOnlyTheVisibleLines() {
        area.setText("1\n2\n3\n4\n5\n6\n7\n8\n9\n10");

        RecordingCanvas canvas = render();

        assertEquals(
                List.of("1", "2", "3", "4", "5", "6", "7"),
                canvas.plainTexts().stream()
                        .map(RecordingCanvas.PlainText::text)
                        .toList());
        assertEquals(
                new RecordingCanvas.Fill(0, 0, 72, 60, 0xC0101418),
                canvas.calls().get(0));
        assertEquals(
                new RecordingCanvas.PushScissor(0, 0, 68, 60), canvas.calls().get(1));
        assertEquals(
                new RecordingCanvas.PlainText("7", 4, 58, TEXT),
                canvas.plainTexts().get(6));
        assertEquals(
                new RecordingCanvas.Fill(68, 0, 72, 60, 0x40FFFFFF),
                canvas.calls().get(10));
        assertEquals(12, canvas.calls().size());

        area.mouseScrolled(10, 10, -1);
        assertEquals(
                List.of("3", "4", "5", "6", "7", "8", "9", "10"),
                render().plainTexts().stream()
                        .map(RecordingCanvas.PlainText::text)
                        .toList());
    }

    @Test
    void caretBlinksAndRestartsOnInput() {
        click(4 + 12, 5);

        assertEquals(new RecordingCanvas.Fill(16, 3, 17, 13, CARET), caret(render()));
        now += 499;
        assertEquals(new RecordingCanvas.Fill(16, 3, 17, 13, CARET), caret(render()));
        now += 1;
        assertEquals(5, render().calls().size());
        now += 500;
        assertEquals(6, render().calls().size());

        now += 500;
        area.keyPressed(InputConstants.KEY_RIGHT, 0);
        assertEquals(new RecordingCanvas.Fill(22, 3, 23, 13, CARET), caret(render()));
    }

    @Test
    void caretOnTheSecondLineIsDrawnThere() {
        click(4 + 12, 4 + 9);

        assertEquals(new RecordingCanvas.Fill(16, 12, 17, 22, CARET), caret(render()));
    }

    @Test
    void selectionIsHighlightedPerLineIncludingTheWrappingSpace() {
        area.text().moveTo(3, false);
        area.text().moveTo(8, true);

        List<RecordingCanvas.Call> calls = render().calls();

        assertEquals(new RecordingCanvas.Fill(22, 4, 37, 13, SELECTION), calls.get(2));
        assertEquals(new RecordingCanvas.Fill(4, 13, 16, 22, SELECTION), calls.get(4));
        assertEquals(7, calls.size());
    }

    @Test
    void selectionEndingAtALineEndDoesNotHighlightTheBreak() {
        area.text().moveTo(3, false);
        area.text().moveTo(5, true);

        List<RecordingCanvas.Call> calls = render().calls();

        assertEquals(new RecordingCanvas.Fill(22, 4, 34, 13, SELECTION), calls.get(2));
        assertEquals(6, calls.size());
    }

    @Test
    void selectionOfOnlyTheWrappingSpaceIsStillVisible() {
        area.text().moveTo(5, false);
        area.text().moveTo(6, true);

        assertEquals(
                new RecordingCanvas.Fill(34, 4, 37, 13, SELECTION),
                render().calls().get(2));
    }

    @Test
    void clickRightOfASplitWordStaysOnItsLine() {
        area.setText("abcdefghijklm");

        click(4 + 62, 5);

        assertEquals(9, area.text().caret());
        assertEquals(new RecordingCanvas.Fill(58, 3, 59, 13, CARET), caret(render()));
    }

    @Test
    void wordSplitInsideALongWordHasNoBreakHighlight() {
        area.setText("abcdefghijklm");
        area.text().moveTo(5, false);
        area.text().moveTo(13, true);

        List<RecordingCanvas.Call> calls = render().calls();

        assertEquals(new RecordingCanvas.Fill(34, 4, 64, 13, SELECTION), calls.get(2));
        assertEquals(new RecordingCanvas.Fill(4, 13, 22, 22, SELECTION), calls.get(4));
    }

    @Test
    void shortcutsSelectCopyCutPasteUndoAndRedo() {
        click(10, 5);

        assertTrue(area.keyPressed(InputConstants.KEY_A, CTRL));
        assertTrue(area.keyPressed(InputConstants.KEY_C, CTRL));
        assertEquals("hello world foo", clipboard.get());
        area.keyPressed(InputConstants.KEY_LEFT, 0);
        area.keyPressed(InputConstants.KEY_RIGHT, CTRL | SHIFT);
        assertTrue(area.keyPressed(InputConstants.KEY_X, CTRL));
        assertEquals("hello ", clipboard.get());
        assertEquals("world foo", area.text().text());

        clipboard.set("a\r\nb§c\t");
        assertTrue(area.keyPressed(InputConstants.KEY_V, CTRL));
        assertEquals("a\nbcworld foo", area.text().text());

        assertTrue(area.keyPressed(InputConstants.KEY_Z, CTRL));
        assertEquals("world foo", area.text().text());
        assertTrue(area.keyPressed(InputConstants.KEY_Y, CTRL));
        assertEquals("a\nbcworld foo", area.text().text());
        area.keyPressed(InputConstants.KEY_Z, CTRL);
        assertTrue(area.keyPressed(InputConstants.KEY_Z, CTRL | SHIFT));
        assertEquals("a\nbcworld foo", area.text().text());
    }

    @Test
    void copyAndCutWithoutSelectionLeaveClipboardAndText() {
        click(10, 5);
        clipboard.set("kept");

        area.keyPressed(InputConstants.KEY_C, CTRL);
        area.keyPressed(InputConstants.KEY_X, CTRL);

        assertEquals("kept", clipboard.get());
        assertEquals("hello world foo", area.text().text());
    }

    @Test
    void altGrLettersAreNotShortcuts() {
        click(10, 5);

        assertFalse(area.keyPressed(InputConstants.KEY_A, CTRL | ALT));
        assertFalse(area.text().hasSelection());
        assertTrue(area.keyPressed(InputConstants.KEY_LEFT, CTRL | ALT));
        assertEquals(0, area.text().caret());
    }

    @Test
    void letterKeysWithoutShortcutModifierAreLeftForCharTyped() {
        click(10, 5);

        assertFalse(area.keyPressed(InputConstants.KEY_A, 0));
        assertFalse(area.keyPressed(InputConstants.KEY_V, SHIFT));
        assertFalse(area.keyPressed(InputConstants.KEY_F1, 0));
    }

    @Test
    void navigationAndEditingKeys() {
        area.setText("one two\nthree");
        click(4 + 1, 5);

        key(InputConstants.KEY_END, 0);
        assertEquals(7, area.text().caret());
        key(InputConstants.KEY_DOWN, 0);
        assertEquals(13, area.text().caret());
        key(InputConstants.KEY_UP, 0);
        assertEquals(7, area.text().caret());
        key(InputConstants.KEY_HOME, 0);
        assertEquals(0, area.text().caret());
        key(InputConstants.KEY_END, CTRL);
        assertEquals(13, area.text().caret());
        key(InputConstants.KEY_HOME, CTRL | SHIFT);
        assertEquals("one two\nthree", area.text().selectedText());
        key(InputConstants.KEY_PAGEDOWN, 0);
        assertEquals(8, area.text().caret());
        key(InputConstants.KEY_PAGEUP, 0);
        assertEquals(0, area.text().caret());
        key(InputConstants.KEY_END, 0);
        key(InputConstants.KEY_LEFT, CTRL);
        assertEquals(4, area.text().caret());
        key(InputConstants.KEY_RIGHT, 0);
        assertEquals(5, area.text().caret());

        key(InputConstants.KEY_BACKSPACE, 0);
        assertEquals("one wo\nthree", area.text().text());
        key(InputConstants.KEY_DELETE, 0);
        assertEquals("one o\nthree", area.text().text());
        key(InputConstants.KEY_DELETE, CTRL);
        assertEquals("one three", area.text().text());
        key(InputConstants.KEY_BACKSPACE, CTRL);
        assertEquals("three", area.text().text());
        key(InputConstants.KEY_RETURN, 0);
        key(InputConstants.KEY_NUMPADENTER, 0);
        assertEquals("\n\nthree", area.text().text());
    }

    @Test
    void typedCharactersIncludingSurrogatePairsAreInserted() {
        area.setText("");
        click(10, 5);

        assertTrue(area.charTyped('a'));
        assertTrue(area.charTyped('\uD83D'));
        assertEquals("a", area.text().text());
        assertTrue(area.charTyped('\uDE00'));
        assertEquals("a😀", area.text().text());
        assertTrue(area.charTyped('日'));
        assertEquals("a😀日", area.text().text());
    }

    @Test
    void brokenSurrogatesAndDisallowedCharactersAreDropped() {
        area.setText("");
        click(10, 5);

        assertTrue(area.charTyped('\uDE00'));
        assertTrue(area.charTyped('\uD83D'));
        assertTrue(area.charTyped('b'));
        assertFalse(area.charTyped('§'));
        assertFalse(area.charTyped('\u0007'));
        assertEquals("b", area.text().text());
    }

    @Test
    void doubleClickSelectsAWord() {
        click(4 + 10, 5);
        now += 249;
        click(4 + 10, 5);

        assertEquals("hello", area.text().selectedText());

        now += 100;
        click(4 + 40, 4 + 9);
        now += 250;
        click(4 + 40, 4 + 9);
        assertFalse(area.text().hasSelection());
    }

    @Test
    void doubleClickNeedsTheSameSpotAndNoShift() {
        click(4 + 6, 5);
        now += 10;
        click(4 + 12, 5);
        assertFalse(area.text().hasSelection());

        now += 10;
        assertTrue(area.mouseClicked(4 + 12, 5, true, now));
        assertFalse(area.text().hasSelection());
        now += 10;
        assertTrue(area.mouseClicked(4 + 24, 5, true, now));
        assertEquals("ll", area.text().selectedText());
    }

    @Test
    void dragSelectsUntilRelease() {
        assertFalse(area.mouseDragged(10, 10));
        click(4 + 6, 5);

        assertTrue(area.mouseDragged(4 + 6, 4 + 9 + 1));
        assertEquals("ello w", area.text().selectedText());
        assertTrue(area.mouseReleased());
        assertFalse(area.mouseReleased());
        assertFalse(area.mouseDragged(4 + 60, 5));
    }

    @Test
    void wheelScrollsThreeLinesOnlyOverTheArea() {
        area.setText("1\n2\n3\n4\n5\n6\n7\n8\n9\n10");

        assertFalse(area.mouseScrolled(72, 10, -1));
        assertTrue(area.mouseScrolled(0, 59, -1));
        // 27 pixels down, line 3 is partly visible at the top.
        assertEquals(
                new RecordingCanvas.PlainText("3", 4, -5, TEXT),
                render().plainTexts().get(0));
    }

    @Test
    void typingBelowTheBottomScrollsTheCaretIntoView() {
        area.setText("");
        click(10, 5);
        for (int i = 0; i < 9; i++) {
            key(InputConstants.KEY_RETURN, 0);
        }

        assertEquals(new RecordingCanvas.Fill(4, 46, 5, 56, CARET), caret(render()));

        key(InputConstants.KEY_HOME, CTRL);
        assertEquals(new RecordingCanvas.Fill(4, 3, 5, 13, CARET), caret(render()));
    }

    @Test
    void scrollbarTakesPressesAndDrags() {
        area.setText("1\n2\n3\n4\n5\n6\n7\n8\n9\n10");

        assertTrue(area.mouseClicked(70, 59, false, now));
        assertFalse(area.isFocused());
        assertEquals("4", render().plainTexts().get(0).text());
        assertTrue(area.mouseDragged(70, 0));
        assertEquals("1", render().plainTexts().get(0).text());
        assertTrue(area.mouseReleased());
    }

    @Test
    void areaAwayFromTheOriginMeasuresFromItsOwnCorner() {
        area.setText("1\n2\n3\n4\n5\n6\n7\n8\n9\n10");
        area.setBounds(10, 20, 82, 80);

        assertEquals(
                List.of("1", "2", "3", "4", "5", "6", "7"),
                render().plainTexts().stream()
                        .map(RecordingCanvas.PlainText::text)
                        .toList());
        assertTrue(click(10, 20));
        assertEquals(0, area.text().caret());
        now += 1000;
        click(10 + 4 + 1, 20 + 4 + 9);
        assertEquals(2, area.text().caret());
        assertFalse(area.mouseScrolled(9, 30, -1));
        assertTrue(area.mouseScrolled(10, 20, -1));
        assertEquals(
                new RecordingCanvas.PlainText("3", 14, 15, TEXT),
                render().plainTexts().get(0));
        now += 1000;
        click(10 + 4 + 1, 20 + 4 + 9);
        assertEquals(8, area.text().caret());
    }

    @Test
    void pageKeysMoveByTheLinesThatFit() {
        area.setText("1\n2\n3\n4\n5\n6\n7\n8\n9\n10");
        area.setBounds(10, 20, 82, 80);
        click(10 + 4 + 1, 20 + 5);

        key(InputConstants.KEY_PAGEDOWN, 0);
        assertEquals(10, area.text().caret());
        key(InputConstants.KEY_PAGEUP, 0);
        assertEquals(0, area.text().caret());
    }

    @Test
    void caretBlinkCountsFromTheFocusingClick() {
        now = 10_250;
        click(4 + 12, 5);

        assertEquals(new RecordingCanvas.Fill(16, 3, 17, 13, CARET), caret(render()));
        now += 500;
        assertEquals(5, render().calls().size());
    }

    @Test
    void typingRestartsTheBlink() {
        area.setText("");
        click(10, 5);
        render();
        now += 500;
        assertEquals(4, render().calls().size());

        area.charTyped('a');
        assertEquals(new RecordingCanvas.Fill(10, 3, 11, 13, CARET), caret(render()));
        now += 500;
        assertEquals(4, render().calls().size());
        area.charTyped('\uD83D');
        area.charTyped('\uDE00');
        assertEquals(new RecordingCanvas.Fill(16, 3, 17, 13, CARET), caret(render()));
    }

    @Test
    void clickOnAPartlyHiddenLineScrollsItIntoView() {
        area.setText("1\n2\n3\n4\n5\n6\n7\n8\n9\n10");
        area.mouseScrolled(10, 10, -1);

        click(4 + 1, 1);

        assertEquals(4, area.text().caret());
        assertEquals(
                new RecordingCanvas.PlainText("3", 4, 4, TEXT),
                render().plainTexts().get(1));
    }

    @Test
    void dragPastTheBottomScrollsTheCaretIntoView() {
        area.setText("1\n2\n3\n4\n5\n6\n7\n8\n9\n10");
        click(10, 5);

        area.mouseDragged(4 + 1, 59);

        assertEquals(12, area.text().caret());
        assertEquals(
                new RecordingCanvas.PlainText("1", 4, -7, TEXT),
                render().plainTexts().get(0));
    }

    @Test
    void selectionStartingAtASplitDrawsNothingOnTheLineBefore() {
        area.setText("abcdefghijklm");
        area.text().moveTo(10, false);
        area.text().moveTo(13, true);

        List<RecordingCanvas.Call> calls = render().calls();

        assertEquals(new RecordingCanvas.PlainText("abcdefghij", 4, 4, TEXT), calls.get(2));
        assertEquals(new RecordingCanvas.Fill(4, 13, 22, 22, SELECTION), calls.get(3));
    }

    private boolean click(double x, double y) {
        return area.mouseClicked(x, y, false, now);
    }

    private void key(int key, int modifiers) {
        assertTrue(area.keyPressed(key, modifiers));
    }

    private RecordingCanvas render() {
        RecordingCanvas canvas = new RecordingCanvas();
        area.render(canvas, now);
        return canvas;
    }

    // The caret is drawn last inside the scissor.
    private static RecordingCanvas.Call caret(RecordingCanvas canvas) {
        List<RecordingCanvas.Call> calls = canvas.calls();
        return calls.get(calls.indexOf(new RecordingCanvas.PopScissor()) - 1);
    }
}
