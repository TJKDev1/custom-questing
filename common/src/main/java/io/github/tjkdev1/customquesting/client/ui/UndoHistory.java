package io.github.tjkdev1.customquesting.client.ui;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

// Undo and redo for EditableText. Typing merges into one step per word, and repeated deleting of single characters
// into one step, until the caret moves some other way.
final class UndoHistory {
    // A quest description is a few thousand characters; this many steps covers a long editing session.
    private static final int LIMIT = 1000;

    // Replacing removed with inserted at start; the caret and anchor are the ones before the edit.
    record Edit(int start, String removed, String inserted, int caret, int anchor) {}

    enum Kind {
        TYPE,
        DELETE,
        OTHER
    }

    private final Deque<Edit> undo = new ArrayDeque<>();
    private final Deque<Edit> redo = new ArrayDeque<>();
    private @Nullable Kind openKind;

    void record(Edit edit, Kind kind) {
        redo.clear();
        Edit last = undo.peekLast();
        Edit merged = last != null && kind == openKind ? merge(last, edit, kind) : null;
        if (merged != null) {
            undo.removeLast();
            undo.addLast(merged);
            return;
        }
        undo.addLast(edit);
        if (undo.size() > LIMIT) {
            undo.removeFirst();
        }
        openKind = kind;
    }

    void close() {
        openKind = null;
    }

    Optional<Edit> undo() {
        close();
        Edit edit = undo.pollLast();
        if (edit != null) {
            redo.addLast(edit);
        }
        return Optional.ofNullable(edit);
    }

    Optional<Edit> redo() {
        close();
        Edit edit = redo.pollLast();
        if (edit != null) {
            undo.addLast(edit);
        }
        return Optional.ofNullable(edit);
    }

    void clear() {
        undo.clear();
        redo.clear();
        close();
    }

    private static @Nullable Edit merge(Edit last, Edit edit, Kind kind) {
        return switch (kind) {
            case TYPE -> mergeTyping(last, edit);
            case DELETE -> mergeDeleting(last, edit);
            case OTHER -> null;
        };
    }

    private static @Nullable Edit mergeTyping(Edit last, Edit edit) {
        boolean continues = last.start() + last.inserted().length() == edit.start();
        boolean startsWord = endsWithWhitespace(last.inserted())
                && !Character.isWhitespace(edit.inserted().charAt(0));
        if (!continues || startsWord || edit.inserted().indexOf('\n') >= 0) {
            return null;
        }
        return new Edit(last.start(), last.removed(), last.inserted() + edit.inserted(), last.caret(), last.anchor());
    }

    private static @Nullable Edit mergeDeleting(Edit last, Edit edit) {
        if (edit.start() + edit.removed().length() == last.start()) {
            return new Edit(edit.start(), edit.removed() + last.removed(), "", last.caret(), last.anchor());
        }
        if (edit.start() == last.start()) {
            return new Edit(last.start(), last.removed() + edit.removed(), "", last.caret(), last.anchor());
        }
        return null;
    }

    private static boolean endsWithWhitespace(String text) {
        return !text.isEmpty() && Character.isWhitespace(text.charAt(text.length() - 1));
    }
}
