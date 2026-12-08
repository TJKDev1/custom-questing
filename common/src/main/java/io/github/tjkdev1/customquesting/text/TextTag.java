package io.github.tjkdev1.customquesting.text;

import net.minecraft.resources.ResourceLocation;

public sealed interface TextTag {
    record Item(ResourceLocation id) implements TextTag {}

    record Quest(ResourceLocation id) implements TextTag {}

    record Image(ResourceLocation path, int width) implements TextTag {}

    record Key(String id) implements TextTag {}
}
