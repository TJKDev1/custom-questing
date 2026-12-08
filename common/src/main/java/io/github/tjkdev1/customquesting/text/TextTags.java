package io.github.tjkdev1.customquesting.text;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import net.minecraft.resources.ResourceLocation;

// Tags not in this registry render as plain text. ponder and guide stay out until their link schemes arrive in M4.
public final class TextTags {
    // Any 9 digits fit in an int, so Integer.parseInt can't overflow.
    private static final int MAX_WIDTH_DIGITS = 9;

    private static final Map<String, BiFunction<String, Map<String, String>, Optional<TextTag>>> READERS = Map.of(
            "item",
            (payload, attributes) -> attributes.isEmpty() ? id(payload).map(TextTag.Item::new) : Optional.empty(),
            "quest",
            (payload, attributes) -> attributes.isEmpty() ? id(payload).map(TextTag.Quest::new) : Optional.empty(),
            "image",
            TextTags::image,
            "key",
            (payload, attributes) -> attributes.isEmpty() ? Optional.of(new TextTag.Key(payload)) : Optional.empty());

    private TextTags() {}

    public static Optional<TextTag> read(String name, String payload, Map<String, String> attributes) {
        BiFunction<String, Map<String, String>, Optional<TextTag>> reader = READERS.get(name);
        return reader == null ? Optional.empty() : reader.apply(payload, attributes);
    }

    private static Optional<TextTag> image(String payload, Map<String, String> attributes) {
        if (!attributes.keySet().equals(Set.of("width"))) {
            return Optional.empty();
        }
        String width = attributes.get("width");
        if (width == null || width.length() > MAX_WIDTH_DIGITS || !width.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return Optional.empty();
        }
        int pixels = Integer.parseInt(width);
        return pixels == 0 ? Optional.empty() : id(payload).map(path -> new TextTag.Image(path, pixels));
    }

    private static Optional<ResourceLocation> id(String payload) {
        return Optional.ofNullable(ResourceLocation.tryParse(payload));
    }
}
