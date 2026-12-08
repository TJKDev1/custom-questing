package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.text.Markup;
import java.util.HashMap;
import java.util.Map;

// Each text is parsed and laid out once per width. Entries never expire: whoever owns the cache clears it when anything
// MarkupSources reads changes. That's a book or resource reload, a quest the player can now see, or a rebound key.
public final class MarkupLayoutCache {
    private final MarkupSources sources;
    private final Map<Key, MarkupLayout> layouts = new HashMap<>();

    public MarkupLayoutCache(MarkupSources sources) {
        this.sources = sources;
    }

    public MarkupLayout layout(String text, int width) {
        return layouts.computeIfAbsent(
                new Key(text, width), key -> MarkupLayout.of(Markup.parse(key.text()), key.width(), sources));
    }

    public void clear() {
        layouts.clear();
    }

    private record Key(String text, int width) {}
}
