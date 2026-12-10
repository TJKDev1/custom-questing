package io.github.tjkdev1.customquesting.client.editor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

// editor-data/item-atlas.json, which format/schema/editor-data/item-atlas.json describes: where each item's icon is in
// the atlas images.
public record ItemAtlas(int iconSize, List<String> images, Map<ResourceLocation, Icon> items) {
    public static final Codec<ItemAtlas> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Codec.INT.fieldOf("icon_size").forGetter(ItemAtlas::iconSize),
                    Codec.STRING.listOf().fieldOf("images").forGetter(ItemAtlas::images),
                    Codec.unboundedMap(ResourceLocation.CODEC, Icon.CODEC)
                            .fieldOf("items")
                            .forGetter(ItemAtlas::items))
            .apply(instance, ItemAtlas::new));

    public record Icon(int image, int x, int y) {
        public static final Codec<Icon> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.INT.fieldOf("image").forGetter(Icon::image),
                        Codec.INT.fieldOf("x").forGetter(Icon::x),
                        Codec.INT.fieldOf("y").forGetter(Icon::y))
                .apply(instance, Icon::new));
    }
}
