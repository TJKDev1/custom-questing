package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

public record Chapter(
        int format,
        @Nullable ResourceLocation book,
        int order,
        QuestText title,
        @Nullable ResourceLocation icon,
        @Nullable QuestText description,
        @Nullable String group,
        List<BackgroundLayer> background) {
    public static final Codec<Chapter> CODEC =
            FormatVersion.migrating(RecordCodecBuilder.create(instance -> instance.group(
                            FormatVersion.FIELD.forGetter(Chapter::format),
                            Fields.optional("book", ResourceLocation.CODEC)
                                    .forGetter(chapter -> Optional.ofNullable(chapter.book)),
                            Fields.optional("order", Fields.INT, 0).forGetter(Chapter::order),
                            Fields.required("title", QuestText.CODEC).forGetter(Chapter::title),
                            Fields.optional("icon", ResourceLocation.CODEC)
                                    .forGetter(chapter -> Optional.ofNullable(chapter.icon)),
                            Fields.optional("description", QuestText.CODEC)
                                    .forGetter(chapter -> Optional.ofNullable(chapter.description)),
                            Fields.optional("group", Fields.KEY)
                                    .forGetter(chapter -> Optional.ofNullable(chapter.group)),
                            Fields.optional("background", Fields.list(BackgroundLayer.CODEC), List.of())
                                    .forGetter(Chapter::background))
                    .apply(
                            instance,
                            (format, book, order, title, icon, description, group, background) -> new Chapter(
                                    format,
                                    book.orElse(null),
                                    order,
                                    title,
                                    icon.orElse(null),
                                    description.orElse(null),
                                    group.orElse(null),
                                    background))));

    public record BackgroundLayer(ResourceLocation texture, double parallax) {
        static final Codec<BackgroundLayer> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Fields.required("texture", ResourceLocation.CODEC).forGetter(BackgroundLayer::texture),
                        Fields.optional("parallax", Codec.doubleRange(0, Double.MAX_VALUE), 1.0)
                                .forGetter(BackgroundLayer::parallax))
                .apply(instance, BackgroundLayer::new));
    }
}
