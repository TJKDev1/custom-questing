package io.github.tjkdev1.customquesting.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tjkdev1.customquesting.client.render.GlyphAdvances;
import io.github.tjkdev1.customquesting.client.render.QuestCanvas;
import net.minecraft.Util;
import net.minecraft.util.StringUtil;

// A multi-line plain text field that wraps words and draws only its visible lines. Shortcuts use Ctrl, or Cmd on
// macOS, as vanilla's do.
public final class TextArea {
    private static final int PADDING = 4;
    private static final int PANEL_COLOR = 0xC0101418;
    private static final int TEXT_COLOR = 0xFFE0E0E0;
    private static final int SELECTION_COLOR = 0x804078C0;
    private static final int CARET_COLOR = 0xFFE0E0E0;
    // Drawn after a line whose line break or wrapping space is selected.
    private static final int SELECTED_BREAK_WIDTH = 3;
    private static final int LINES_PER_WHEEL_STEP = 3;
    private static final long BLINK_MILLIS = 500;
    // Vanilla's double-click window in its selection lists.
    private static final long DOUBLE_CLICK_MILLIS = 250;
    // GLFW modifier bits; InputConstants names only MOD_CONTROL.
    private static final int MOD_SHIFT = 1;
    private static final int MOD_ALT = 4;
    private static final int MOD_SUPER = 8;
    private static final int SHORTCUT_MODIFIER =
            Util.getPlatform() == Util.OS.OSX ? MOD_SUPER : InputConstants.MOD_CONTROL;
    private static final char NO_SURROGATE = 0;

    private final EditableText text;
    private final TextClipboard clipboard;
    private final Scroller scroller = new Scroller();
    private final Scrollbar scrollbar = new Scrollbar(scroller);
    private int left;
    private int top;
    private int right;
    private int bottom;
    private boolean focused;
    private boolean restartBlink;
    private long blinkStart;
    private boolean selectingWithMouse;
    private long lastClickMillis = Long.MIN_VALUE / 2;
    private int lastClickIndex = -1;
    // Characters outside the Basic Multilingual Plane arrive as two charTyped calls.
    private char pendingHighSurrogate = NO_SURROGATE;

    public TextArea(GlyphAdvances widths, TextClipboard clipboard) {
        this.text = new EditableText(widths);
        this.clipboard = clipboard;
    }

    public EditableText text() {
        return text;
    }

    public void setText(String value) {
        text.setText(value);
        updateScroll();
    }

    public void setBounds(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        // The scrollbar's space is always kept, so showing it never re-wraps the text.
        text.setWidth(textRight() - textLeft());
        scrollbar.setBounds(right - Scrollbar.WIDTH, top, bottom);
        updateScroll();
    }

    public boolean isFocused() {
        return focused;
    }

    public void setFocused(boolean focused) {
        this.focused = focused;
        restartBlink = true;
    }

    public void render(QuestCanvas canvas, long nowMillis) {
        if (restartBlink) {
            blinkStart = nowMillis;
            restartBlink = false;
        }
        TextLayout layout = text.layout();
        canvas.fill(left, top, right, bottom, PANEL_COLOR);
        canvas.pushScissor(left, top, right - Scrollbar.WIDTH, bottom);
        int offset = scroller.offset();
        int first = Math.max(0, (offset - PADDING) / TextLayout.LINE_HEIGHT);
        int end = Math.min(layout.lineCount(), Math.ceilDiv(offset + bottom - top - PADDING, TextLayout.LINE_HEIGHT));
        for (int line = first; line < end; line++) {
            int y = lineY(line);
            renderSelection(canvas, layout, line, y);
            canvas.plainText(text.text(), layout.lineStart(line), layout.lineEnd(line), textLeft(), y, TEXT_COLOR);
        }
        if (focused && (nowMillis - blinkStart) / BLINK_MILLIS % 2 == 0) {
            int x = textLeft() + (int) layout.x(text.caret());
            int y = lineY(layout.lineOf(text.caret()));
            canvas.fill(x, y - 1, x + 1, y + TextLayout.LINE_HEIGHT, CARET_COLOR);
        }
        canvas.popScissor();
        scrollbar.render(canvas);
    }

    public boolean keyPressed(int key, int modifiers) {
        if (!focused) {
            return false;
        }
        boolean shift = (modifiers & MOD_SHIFT) != 0;
        // Windows reports AltGr as Ctrl+Alt, and layouts type letters with it, so a shortcut needs Alt up, as vanilla's
        // Screen.isCopy and isPaste do.
        boolean shortcut = (modifiers & SHORTCUT_MODIFIER) != 0 && (modifiers & MOD_ALT) == 0;
        switch (key) {
            case InputConstants.KEY_A,
                    InputConstants.KEY_C,
                    InputConstants.KEY_X,
                    InputConstants.KEY_V,
                    InputConstants.KEY_Y,
                    InputConstants.KEY_Z -> {
                if (!shortcut) {
                    return false;
                }
                runShortcut(key, shift);
            }
            case InputConstants.KEY_LEFT -> text.moveLeft(shortcut, shift);
            case InputConstants.KEY_RIGHT -> text.moveRight(shortcut, shift);
            case InputConstants.KEY_UP -> text.moveLines(-1, shift);
            case InputConstants.KEY_DOWN -> text.moveLines(1, shift);
            case InputConstants.KEY_PAGEUP -> text.moveLines(-visibleLines(), shift);
            case InputConstants.KEY_PAGEDOWN -> text.moveLines(visibleLines(), shift);
            case InputConstants.KEY_HOME -> {
                if (shortcut) {
                    text.moveTo(0, shift);
                } else {
                    text.moveLineStart(shift);
                }
            }
            case InputConstants.KEY_END -> {
                if (shortcut) {
                    text.moveTo(text.text().length(), shift);
                } else {
                    text.moveLineEnd(shift);
                }
            }
            case InputConstants.KEY_BACKSPACE -> text.deleteBackward(shortcut);
            case InputConstants.KEY_DELETE -> text.deleteForward(shortcut);
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> text.type("\n");
            default -> {
                return false;
            }
        }
        afterInput();
        return true;
    }

    // Text from an input method arrives here too, once the player commits it.
    public boolean charTyped(char c) {
        if (!focused) {
            return false;
        }
        if (Character.isHighSurrogate(c)) {
            pendingHighSurrogate = c;
            return true;
        }
        char high = pendingHighSurrogate;
        pendingHighSurrogate = NO_SURROGATE;
        if (Character.isLowSurrogate(c)) {
            if (high != NO_SURROGATE) {
                text.type(new String(new char[] {high, c}));
                afterInput();
            }
            return true;
        }
        if (!StringUtil.isAllowedChatCharacter(c)) {
            return false;
        }
        text.type(String.valueOf(c));
        afterInput();
        return true;
    }

    public boolean mouseClicked(double mouseX, double mouseY, boolean shift, long nowMillis) {
        if (scrollbar.mouseClicked(mouseX, mouseY)) {
            return true;
        }
        if (!contains(mouseX, mouseY)) {
            setFocused(false);
            return false;
        }
        setFocused(true);
        int index = indexAt(mouseX, mouseY);
        if (!shift && index == lastClickIndex && nowMillis - lastClickMillis < DOUBLE_CLICK_MILLIS) {
            text.selectWordAt(index);
            lastClickIndex = -1;
        } else {
            text.moveTo(index, shift);
            selectingWithMouse = true;
            lastClickIndex = index;
            lastClickMillis = nowMillis;
        }
        afterInput();
        return true;
    }

    public boolean mouseDragged(double mouseX, double mouseY) {
        if (scrollbar.mouseDragged(mouseY)) {
            return true;
        }
        if (!selectingWithMouse) {
            return false;
        }
        text.moveTo(indexAt(mouseX, mouseY), true);
        afterInput();
        return true;
    }

    public boolean mouseReleased() {
        boolean selecting = selectingWithMouse;
        selectingWithMouse = false;
        return scrollbar.mouseReleased() || selecting;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (!contains(mouseX, mouseY)) {
            return false;
        }
        scroller.scrollBy((int) Math.round(-amount * LINES_PER_WHEEL_STEP * TextLayout.LINE_HEIGHT));
        return true;
    }

    private void runShortcut(int key, boolean shift) {
        switch (key) {
            case InputConstants.KEY_A -> text.selectAll();
            case InputConstants.KEY_C -> {
                if (text.hasSelection()) {
                    clipboard.set(text.selectedText());
                }
            }
            case InputConstants.KEY_X -> {
                if (text.hasSelection()) {
                    clipboard.set(text.selectedText());
                    text.deleteBackward(false);
                }
            }
            case InputConstants.KEY_V -> text.insert(StringUtil.filterText(clipboard.get(), true));
            case InputConstants.KEY_Y -> text.redo();
            case InputConstants.KEY_Z -> {
                if (shift) {
                    text.redo();
                } else {
                    text.undo();
                }
            }
            default -> throw new IllegalStateException("Key " + key + " is not a text shortcut");
        }
    }

    private void renderSelection(QuestCanvas canvas, TextLayout layout, int line, int y) {
        int start = layout.lineStart(line);
        int end = layout.lineEnd(line);
        int selectionStart = text.selectionStart();
        int selectionEnd = text.selectionEnd();
        if (!text.hasSelection() || selectionStart > end || selectionEnd <= start) {
            return;
        }
        boolean breakSelected = selectionEnd > end && line + 1 < layout.lineCount() && layout.lineStart(line + 1) > end;
        int from = Math.max(selectionStart, start);
        int x0 = textLeft() + (int) layout.width(start, from);
        int x1 = textLeft() + (int) layout.width(start, Math.min(selectionEnd, end));
        if (breakSelected) {
            x1 += SELECTED_BREAK_WIDTH;
        }
        if (x1 > x0) {
            canvas.fill(x0, y, x1, y + TextLayout.LINE_HEIGHT, SELECTION_COLOR);
        }
    }

    private void afterInput() {
        restartBlink = true;
        updateScroll();
        int caretTop = PADDING + text.layout().lineOf(text.caret()) * TextLayout.LINE_HEIGHT;
        scroller.reveal(caretTop - PADDING, caretTop + TextLayout.LINE_HEIGHT + PADDING);
    }

    private void updateScroll() {
        scroller.resize(bottom - top, text.layout().lineCount() * TextLayout.LINE_HEIGHT + 2 * PADDING);
    }

    private int indexAt(double mouseX, double mouseY) {
        int line = Math.floorDiv((int) Math.floor(mouseY) - top - PADDING + scroller.offset(), TextLayout.LINE_HEIGHT);
        int clamped = Math.clamp(line, 0, text.layout().lineCount() - 1);
        return text.layout().indexAt(clamped, (float) (mouseX - textLeft()));
    }

    private int visibleLines() {
        return Math.max(1, (bottom - top - 2 * PADDING) / TextLayout.LINE_HEIGHT);
    }

    private int lineY(int line) {
        return top + PADDING + line * TextLayout.LINE_HEIGHT - scroller.offset();
    }

    private int textLeft() {
        return left + PADDING;
    }

    private int textRight() {
        return right - Scrollbar.WIDTH - PADDING;
    }

    private boolean contains(double x, double y) {
        return x >= left && x < right && y >= top && y < bottom;
    }
}
