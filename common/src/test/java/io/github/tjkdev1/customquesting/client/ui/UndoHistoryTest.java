package io.github.tjkdev1.customquesting.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tjkdev1.customquesting.client.ui.UndoHistory.Edit;
import io.github.tjkdev1.customquesting.client.ui.UndoHistory.Kind;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class UndoHistoryTest {
    private final UndoHistory history = new UndoHistory();

    @Test
    void typingMergesUntilAWordStartsAfterWhitespace() {
        type(0, "a");
        type(1, "b");
        type(2, " ");
        type(3, " ");
        type(4, "c");

        assertEquals(Optional.of(new Edit(4, "", "c", 4, 4)), history.undo());
        assertEquals(Optional.of(new Edit(0, "", "ab  ", 0, 0)), history.undo());
        assertTrue(history.undo().isEmpty());
    }

    @Test
    void lineBreakIsItsOwnStep() {
        type(0, "a");
        type(1, "\n");
        type(2, "b");

        assertEquals(Optional.of(new Edit(2, "", "b", 2, 2)), history.undo());
        assertEquals(Optional.of(new Edit(1, "", "\n", 1, 1)), history.undo());
        assertEquals(Optional.of(new Edit(0, "", "a", 0, 0)), history.undo());
    }

    @Test
    void typingElsewhereStartsANewStep() {
        type(0, "a");
        type(5, "b");

        assertEquals(Optional.of(new Edit(5, "", "b", 5, 5)), history.undo());
    }

    @Test
    void backspacesAndForwardDeletesMerge() {
        history.record(new Edit(4, "d", "", 5, 5), Kind.DELETE);
        history.record(new Edit(3, "c", "", 4, 4), Kind.DELETE);
        assertEquals(Optional.of(new Edit(3, "cd", "", 5, 5)), history.undo());

        history.record(new Edit(3, "x", "", 3, 3), Kind.DELETE);
        history.record(new Edit(3, "y", "", 3, 3), Kind.DELETE);
        assertEquals(Optional.of(new Edit(3, "xy", "", 3, 3)), history.undo());

        history.record(new Edit(3, "x", "", 3, 3), Kind.DELETE);
        history.record(new Edit(7, "y", "", 7, 7), Kind.DELETE);
        assertEquals(Optional.of(new Edit(7, "y", "", 7, 7)), history.undo());
    }

    @Test
    void differentKindsAndClosedStepsDoNotMerge() {
        type(0, "a");
        history.record(new Edit(1, "", "b", 1, 1), Kind.OTHER);
        history.record(new Edit(2, "", "c", 2, 2), Kind.OTHER);
        type(3, "d");
        history.close();
        type(4, "e");

        assertEquals(Optional.of(new Edit(4, "", "e", 4, 4)), history.undo());
        assertEquals(Optional.of(new Edit(3, "", "d", 3, 3)), history.undo());
        assertEquals(Optional.of(new Edit(2, "", "c", 2, 2)), history.undo());
        assertEquals(Optional.of(new Edit(1, "", "b", 1, 1)), history.undo());
    }

    @Test
    void redoReplaysUndoneStepsUntilANewEdit() {
        type(0, "a");
        history.close();
        type(1, "b");
        history.undo();
        history.undo();

        assertEquals(Optional.of(new Edit(0, "", "a", 0, 0)), history.redo());
        type(1, "c");
        assertTrue(history.redo().isEmpty());
        assertEquals(Optional.of(new Edit(1, "", "c", 1, 1)), history.undo());
    }

    @Test
    void undoAfterRedoDoesNotMergeWithTheRedoneStep() {
        type(0, "a");
        history.undo();
        history.redo();
        type(1, "b");

        assertEquals(Optional.of(new Edit(1, "", "b", 1, 1)), history.undo());
    }

    @Test
    void typingAfterUndoOrRedoStartsANewStep() {
        type(0, "a");
        history.close();
        type(1, "b");
        history.undo();
        type(1, "c");
        assertEquals(Optional.of(new Edit(1, "", "c", 1, 1)), history.undo());

        history.redo();
        type(2, "d");
        assertEquals(Optional.of(new Edit(2, "", "d", 2, 2)), history.undo());
    }

    @Test
    void keepsTheLastThousandSteps() {
        for (int i = 0; i < 1001; i++) {
            history.record(new Edit(i, "", "x", i, i), Kind.OTHER);
        }

        for (int i = 1000; i > 0; i--) {
            assertEquals(i, history.undo().orElseThrow().start());
        }
        assertTrue(history.undo().isEmpty());
    }

    @Test
    void clearForgetsEverything() {
        type(0, "a");
        history.undo();
        type(0, "b");
        history.clear();

        assertTrue(history.undo().isEmpty());
        assertTrue(history.redo().isEmpty());
        type(0, "c");
        type(1, "d");
        assertEquals(Optional.of(new Edit(0, "", "cd", 0, 0)), history.undo());
    }

    private void type(int at, String text) {
        history.record(new Edit(at, "", text, at, at), Kind.TYPE);
    }
}
