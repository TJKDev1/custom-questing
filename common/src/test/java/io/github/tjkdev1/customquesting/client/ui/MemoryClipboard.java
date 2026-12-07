package io.github.tjkdev1.customquesting.client.ui;

final class MemoryClipboard implements TextClipboard {
    private String text = "";

    @Override
    public String get() {
        return text;
    }

    @Override
    public void set(String text) {
        this.text = text;
    }
}
