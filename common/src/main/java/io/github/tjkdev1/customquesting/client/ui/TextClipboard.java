package io.github.tjkdev1.customquesting.client.ui;

import net.minecraft.client.KeyboardHandler;

// The system clipboard, behind an interface so widget tests don't need a game window.
public interface TextClipboard {
    String get();

    void set(String text);

    static TextClipboard of(KeyboardHandler keyboard) {
        return new TextClipboard() {
            @Override
            public String get() {
                return keyboard.getClipboard();
            }

            @Override
            public void set(String text) {
                keyboard.setClipboard(text);
            }
        };
    }
}
