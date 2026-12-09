package io.github.tjkdev1.customquesting.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EditableTextTest {
    private final EditableText text = new EditableText(TextLayoutTest.WIDTHS);

    EditableTextTest() {
        text.setWidth(60);
    }

    @Test
    void typingInsertsAtTheCaretAndReplacesTheSelection() {
        text.type("helo");
        text.moveLeft(false, false);
        text.type("l");
        assertState("hell|o");

        text.moveLeft(false, true);
        text.moveLeft(false, true);
        assertEquals("ll", text.selectedText());
        text.type("L");
        assertState("heL|o");
    }

    @Test
    void setTextPutsTheCaretAtTheEndAndForgetsHistory() {
        text.type("a");
        text.setText("hello");

        assertState("hello|");
        assertFalse(text.undo());
    }

    @Test
    void backspaceDeletesOneCodePointOrTheSelectionOrAWord() {
        text.setText("ab 😀");
        text.deleteBackward(false);
        assertState("ab |");

        text.setText("one two  ");
        text.deleteBackward(true);
        assertState("one |");

        text.moveLeft(false, true);
        text.moveLeft(false, true);
        text.deleteBackward(true);
        assertState("on|");

        text.moveTo(0, false);
        text.deleteBackward(false);
        assertState("|on");
    }

    @Test
    void deleteRemovesOneCodePointOrTheSelectionOrAWord() {
        text.setText("😀b one two");
        text.moveTo(0, false);
        text.deleteForward(false);
        assertState("|b one two");

        text.deleteForward(true);
        assertState("|one two");

        text.moveRight(false, true);
        text.deleteForward(true);
        assertState("|ne two");

        text.moveTo(6, false);
        text.deleteForward(false);
        assertState("ne two|");
    }

    @Test
    void arrowsStepOverSurrogatePairsAndWords() {
        text.setText("a😀 bc  de");
        text.moveTo(0, false);

        text.moveRight(false, false);
        text.moveRight(false, false);
        assertState("a😀| bc  de");
        text.moveLeft(false, false);
        assertState("a|😀 bc  de");

        text.moveRight(true, false);
        assertState("a😀 |bc  de");
        text.moveRight(true, false);
        assertState("a😀 bc  |de");
        text.moveRight(true, false);
        text.moveRight(true, false);
        assertState("a😀 bc  de|");
        text.moveLeft(true, false);
        assertState("a😀 bc  |de");
        text.moveLeft(true, false);
        assertState("a😀 |bc  de");
        text.moveTo(0, false);
        text.moveLeft(true, false);
        assertState("|a😀 bc  de");
    }

    @Test
    void arrowWithoutShiftCollapsesTheSelectionToItsEdge() {
        text.setText("abcd");
        text.moveTo(1, false);
        text.moveTo(3, true);

        text.moveLeft(false, false);
        assertState("a|bcd");

        text.moveTo(3, true);
        text.moveRight(false, false);
        assertState("abc|d");
    }

    @Test
    void upAndDownKeepTheCaretColumnAcrossShortLines() {
        text.setText("abcdefgh\nab\nabcdefgh");
        text.moveTo(6, false);

        text.moveLines(1, false);
        assertEquals(11, text.caret());
        text.moveLines(1, false);
        assertEquals(18, text.caret());
        text.moveLines(1, false);
        assertEquals(18, text.caret());
        text.moveLines(-5, true);
        assertEquals(6, text.caret());
        assertEquals("gh\nab\nabcdef", text.selectedText());
    }

    @Test
    void typingForgetsTheCaretColumn() {
        text.setText("abcdefgh\nab\nabcdefgh");
        text.moveTo(6, false);
        text.moveLines(1, false);
        text.type("x");

        text.moveLines(1, false);

        assertEquals(16, text.caret());
    }

    @Test
    void undoAndRedoForgetTheCaretColumn() {
        text.setText("abcdefgh\nab\nabcdefgh");
        text.moveTo(1, false);
        text.type("x");
        text.moveTo(7, false);
        text.moveLines(1, false);

        text.undo();
        text.moveLines(1, false);
        assertEquals(10, text.caret());

        text.redo();
        text.moveLines(1, false);
        assertEquals(12, text.caret());
    }

    @Test
    void homeAndEndUseTheWrappedLine() {
        text.setText("hello world foo");
        text.moveTo(8, false);

        text.moveLineStart(false);
        assertEquals(6, text.caret());
        text.moveLineEnd(true);
        assertEquals("world foo", text.selectedText());
    }

    @Test
    void endOnASplitWordStaysOnTheLine() {
        text.setText("abcdefghijklm");
        text.moveTo(1, false);

        text.moveLineEnd(false);
        assertEquals(9, text.caret());
        text.moveLineEnd(false);
        assertEquals(9, text.caret());
    }

    @Test
    void selectAllAndWordSelection() {
        text.setText("one  two");

        text.selectAll();
        assertEquals("one  two", text.selectedText());
        text.selectWordAt(1);
        assertEquals("one", text.selectedText());
        text.selectWordAt(4);
        assertEquals("  ", text.selectedText());
        text.selectWordAt(8);
        assertEquals("two", text.selectedText());
        assertEquals(8, text.caret());
    }

    @Test
    void undoRestoresTextCaretAndSelectionAndRedoReappliesIt() {
        text.setText("hello world");
        text.moveTo(6, false);
        text.moveTo(11, true);
        text.type("there");
        assertState("hello there|");

        assertTrue(text.undo());
        assertState("hello [world|");
        assertTrue(text.redo());
        assertState("hello there|");
        assertTrue(text.undo());
        assertFalse(text.undo());
        assertTrue(text.redo());
        assertFalse(text.redo());
    }

    @Test
    void typingAWordIsOneUndoStepAndPasteIsItsOwn() {
        text.type("a");
        text.type("b");
        text.insert("c");
        text.type("d");

        text.undo();
        assertState("abc|");
        text.undo();
        assertState("ab|");
        text.undo();
        assertState("|");
    }

    @Test
    void movingTheCaretStopsTypingFromMerging() {
        text.type("a");
        text.moveLeft(false, false);
        text.moveRight(false, false);
        text.type("b");

        text.undo();
        assertState("a|");
    }

    @Test
    void selectingStopsTypingFromMerging() {
        text.type("a");
        text.selectAll();
        text.type("b");
        text.undo();
        assertState("[a|");

        text.type("c");
        text.selectWordAt(0);
        text.type("d");
        text.undo();
        assertState("[c|");
    }

    @Test
    void repeatedCharacterDeletesAreOneUndoStepAndWordDeletesAreEachTheirOwn() {
        text.setText("one two three");
        text.deleteBackward(false);
        text.deleteBackward(false);
        text.undo();
        assertState("one two three|");

        text.deleteBackward(true);
        text.deleteBackward(true);
        text.undo();
        assertState("one two |");

        text.moveTo(0, false);
        text.deleteForward(false);
        text.deleteForward(false);
        text.undo();
        assertState("|one two ");

        text.deleteForward(true);
        text.deleteForward(true);
        text.undo();
        assertState("|two ");
    }

    @Test
    void arrowsAndWordDeletesStopAtTheEnds() {
        text.setText("ab");
        text.moveTo(0, false);
        text.moveLeft(false, false);
        assertState("|ab");
        text.moveTo(2, false);
        text.moveRight(false, false);
        assertState("ab|");

        text.moveLeft(true, false);
        assertState("|ab");
        text.setText("  ab");
        text.moveTo(2, false);
        text.deleteBackward(true);
        assertState("|ab");
    }

    @Test
    void doubleClickStopsTypingFromMerging() {
        text.type("a");
        text.type(" ");
        text.selectWordAt(2);
        text.type(" ");

        text.undo();
        assertState("a |");
    }

    @Test
    void emptyInsertWithoutSelectionDoesNothing() {
        text.type("a");
        text.insert("");

        text.undo();
        assertState("|");
    }

    // The caret is "|"; "[" marks the anchor when there is a selection.
    private void assertState(String expected) {
        StringBuilder actual = new StringBuilder(text.text());
        actual.insert(text.caret(), '|');
        if (text.hasSelection()) {
            int anchor = text.caret() == text.selectionStart() ? text.selectionEnd() + 1 : text.selectionStart();
            actual.insert(anchor, '[');
        }
        assertEquals(expected, actual.toString());
    }
}
