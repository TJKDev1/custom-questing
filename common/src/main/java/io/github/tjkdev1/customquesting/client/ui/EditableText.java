package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.client.render.GlyphAdvances;

// Plain text with a caret, a selection, undo and wrapping. The selection runs from the anchor to the caret. The caret
// moves by code points, so it never stops inside a surrogate pair.
public final class EditableText {
    private static final float NO_GOAL = -1;

    private final TextLayout layout;
    private final UndoHistory history = new UndoHistory();
    private String text = "";
    private int caret;
    private int anchor;
    private int width;
    // The x the caret returns to on each line while it moves up and down.
    private float goalX = NO_GOAL;

    public EditableText(GlyphAdvances widths) {
        this.layout = new TextLayout(widths);
    }

    public TextLayout layout() {
        return layout;
    }

    public String text() {
        return text;
    }

    public int caret() {
        return caret;
    }

    public int selectionStart() {
        return Math.min(caret, anchor);
    }

    public int selectionEnd() {
        return Math.max(caret, anchor);
    }

    public boolean hasSelection() {
        return caret != anchor;
    }

    public String selectedText() {
        return text.substring(selectionStart(), selectionEnd());
    }

    public void setWidth(int width) {
        this.width = width;
        layout.layout(text, width);
    }

    public void setText(String text) {
        this.text = text;
        caret = text.length();
        anchor = caret;
        goalX = NO_GOAL;
        history.clear();
        layout.layout(text, width);
    }

    public void type(String typed) {
        replaceSelection(typed, UndoHistory.Kind.TYPE);
    }

    public void insert(String inserted) {
        replaceSelection(inserted, UndoHistory.Kind.OTHER);
    }

    public void deleteBackward(boolean word) {
        if (hasSelection()) {
            replaceSelection("", UndoHistory.Kind.OTHER);
        } else if (caret > 0) {
            int start = word ? previousWordStart(caret) : text.offsetByCodePoints(caret, -1);
            replace(start, caret, "", word ? UndoHistory.Kind.OTHER : UndoHistory.Kind.DELETE);
        }
    }

    public void deleteForward(boolean word) {
        if (hasSelection()) {
            replaceSelection("", UndoHistory.Kind.OTHER);
        } else if (caret < text.length()) {
            int end = word ? nextWordStart(caret) : text.offsetByCodePoints(caret, 1);
            replace(caret, end, "", word ? UndoHistory.Kind.OTHER : UndoHistory.Kind.DELETE);
        }
    }

    public boolean undo() {
        return history.undo()
                .map(edit -> {
                    int end = edit.start() + edit.inserted().length();
                    setContent(text.substring(0, edit.start()) + edit.removed() + text.substring(end));
                    select(edit.anchor(), edit.caret());
                    return true;
                })
                .orElse(false);
    }

    public boolean redo() {
        return history.redo()
                .map(edit -> {
                    int end = edit.start() + edit.removed().length();
                    setContent(text.substring(0, edit.start()) + edit.inserted() + text.substring(end));
                    int after = edit.start() + edit.inserted().length();
                    select(after, after);
                    return true;
                })
                .orElse(false);
    }

    public void moveTo(int index, boolean extend) {
        moveCaret(index, extend);
        goalX = NO_GOAL;
    }

    public void moveLeft(boolean word, boolean extend) {
        if (hasSelection() && !extend) {
            moveTo(selectionStart(), false);
        } else if (caret > 0) {
            moveTo(word ? previousWordStart(caret) : text.offsetByCodePoints(caret, -1), extend);
        }
    }

    public void moveRight(boolean word, boolean extend) {
        if (hasSelection() && !extend) {
            moveTo(selectionEnd(), false);
        } else if (caret < text.length()) {
            moveTo(word ? nextWordStart(caret) : text.offsetByCodePoints(caret, 1), extend);
        }
    }

    public void moveLines(int lines, boolean extend) {
        if (goalX == NO_GOAL) {
            goalX = layout.x(caret);
        }
        int line = Math.clamp((long) layout.lineOf(caret) + lines, 0, layout.lineCount() - 1);
        moveCaret(layout.indexAt(line, goalX), extend);
    }

    public void moveLineStart(boolean extend) {
        moveTo(layout.lineStart(layout.lineOf(caret)), extend);
    }

    public void moveLineEnd(boolean extend) {
        moveTo(layout.caretEnd(layout.lineOf(caret)), extend);
    }

    public void selectAll() {
        history.close();
        select(0, text.length());
        goalX = NO_GOAL;
    }

    // Selects the run of non-whitespace around the index, or the whitespace there if the index is between words.
    public void selectWordAt(int index) {
        boolean whitespace = index < text.length() && Character.isWhitespace(text.charAt(index));
        int start = index;
        while (start > 0 && Character.isWhitespace(text.charAt(start - 1)) == whitespace) {
            start--;
        }
        int end = index;
        while (end < text.length() && Character.isWhitespace(text.charAt(end)) == whitespace) {
            end++;
        }
        history.close();
        select(start, end);
        goalX = NO_GOAL;
    }

    private void replaceSelection(String inserted, UndoHistory.Kind kind) {
        if (hasSelection() || !inserted.isEmpty()) {
            replace(selectionStart(), selectionEnd(), inserted, kind);
        }
    }

    private void replace(int start, int end, String inserted, UndoHistory.Kind kind) {
        history.record(new UndoHistory.Edit(start, text.substring(start, end), inserted, caret, anchor), kind);
        setContent(text.substring(0, start) + inserted + text.substring(end));
        int after = start + inserted.length();
        select(after, after);
        goalX = NO_GOAL;
    }

    private void setContent(String text) {
        this.text = text;
        layout.layout(text, width);
    }

    private void moveCaret(int index, boolean extend) {
        history.close();
        caret = index;
        if (!extend) {
            anchor = index;
        }
    }

    private void select(int anchor, int caret) {
        this.anchor = anchor;
        this.caret = caret;
    }

    private int previousWordStart(int index) {
        int i = index;
        while (i > 0 && Character.isWhitespace(text.charAt(i - 1))) {
            i--;
        }
        while (i > 0 && !Character.isWhitespace(text.charAt(i - 1))) {
            i--;
        }
        return i;
    }

    private int nextWordStart(int index) {
        int i = index;
        while (i < text.length() && !Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i;
    }
}
