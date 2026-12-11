package io.github.tjkdev1.customquesting.client.ui;

import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

// What the markup layout reads from the game: the font, quest titles and visibility, key bindings and image sizes.
public interface MarkupSources {
    float advance(int codePoint, boolean bold);

    // The text of a link to the quest. Empty shows the tag as written.
    Optional<String> questTitle(ResourceLocation quest);

    // False for a quest the link can't select, such as a hidden quest the player hasn't revealed yet. Its link shows
    // as plain text, so questTitle must not return a title the player isn't allowed to see.
    boolean canSee(ResourceLocation quest);

    // The key's current binding, or empty if no key mapping has this name.
    Optional<String> keyName(String key);

    // The height that keeps the image's aspect ratio at this width.
    int imageHeight(ResourceLocation image, int width);
}
