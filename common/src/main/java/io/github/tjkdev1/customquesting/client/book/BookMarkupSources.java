package io.github.tjkdev1.customquesting.client.book;

import io.github.tjkdev1.customquesting.client.render.GlyphAdvances;
import io.github.tjkdev1.customquesting.client.ui.MarkupSources;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// Quest text in the book links only to quests of the chapter it shows. The client holds no other quest's title, and
// never a hidden quest's before the player can see it, so a link to any other quest shows otherQuest as plain text.
final class BookMarkupSources implements MarkupSources {
    private final GlyphAdvances regular;
    private final GlyphAdvances bold;
    private final Function<String, Optional<String>> keyNames;
    private final String otherQuest;
    private @Nullable ChapterMap chapter;

    BookMarkupSources(
            GlyphAdvances regular, GlyphAdvances bold, Function<String, Optional<String>> keyNames, String otherQuest) {
        this.regular = regular;
        this.bold = bold;
        this.keyNames = keyNames;
        this.otherQuest = otherQuest;
    }

    // Must run on the client thread.
    static Optional<String> boundKey(String name) {
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            if (mapping.getName().equals(name)) {
                return Optional.of(mapping.getTranslatedKeyMessage().getString());
            }
        }
        return Optional.empty();
    }

    // The layouts already made from the previous chapter keep its titles, so clear the cache along with this.
    void show(@Nullable ChapterMap shown) {
        chapter = shown;
    }

    @Override
    public float advance(int codePoint, boolean isBold) {
        return (isBold ? bold : regular).advance(codePoint);
    }

    @Override
    public Optional<String> questTitle(ResourceLocation quest) {
        int node = node(quest);
        return Optional.of(node < 0 ? otherQuest : chapter().titles[node]);
    }

    @Override
    public boolean canSee(ResourceLocation quest) {
        return node(quest) >= 0;
    }

    @Override
    public Optional<String> keyName(String key) {
        return keyNames.apply(key);
    }

    // TODO(#395): read the image's size.
    @Override
    public int imageHeight(ResourceLocation image, int width) {
        return 0;
    }

    // An error node has a title but no quest, so it can't be shown in the panel.
    private int node(ResourceLocation quest) {
        if (chapter == null) {
            return -1;
        }
        int node = chapter.indexOf(quest);
        return node >= 0 && chapter.quests[node] != null ? node : -1;
    }

    private ChapterMap chapter() {
        if (chapter == null) {
            throw new IllegalStateException("A quest title was read with no chapter shown");
        }
        return chapter;
    }
}
