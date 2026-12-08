package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JavaOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

public record Book(
        int format,
        boolean experimental,
        @Nullable ResourceLocation theme,
        Claim claim,
        List<ChapterGroup> chapterGroups,
        boolean keybind,
        boolean inventoryButton,
        boolean bookItem) {
    public static final Codec<Book> CODEC =
            FormatVersion.migrating(RecordCodecBuilder.create(instance -> instance.group(
                            FormatVersion.FIELD.forGetter(Book::format),
                            Fields.optional("experimental", Codec.BOOL, false).forGetter(Book::experimental),
                            Fields.optional("theme", ResourceLocation.CODEC)
                                    .forGetter(book -> Optional.ofNullable(book.theme)),
                            Fields.optional("claim", Claim.CODEC, Claim.MANUAL).forGetter(Book::claim),
                            Fields.optional("chapter_groups", Fields.list(ChapterGroup.CODEC), List.of())
                                    .forGetter(Book::chapterGroups),
                            Fields.optional("keybind", Codec.BOOL, true).forGetter(Book::keybind),
                            Fields.optional("inventory_button", Codec.BOOL, true)
                                    .forGetter(Book::inventoryButton),
                            Fields.optional("book_item", Codec.BOOL, false).forGetter(Book::bookItem))
                    .apply(
                            instance,
                            (format, experimental, theme, claim, chapterGroups, keybind, inventoryButton, bookItem) ->
                                    new Book(
                                            format,
                                            experimental,
                                            theme.orElse(null),
                                            claim,
                                            chapterGroups,
                                            keybind,
                                            inventoryButton,
                                            bookItem))));
    // The book a pack without a book file gets: every field at its default.
    public static final Book DEFAULT = CODEC.parse(JavaOps.INSTANCE, Map.of("format", FormatVersion.CURRENT))
            .getOrThrow();

    public record ChapterGroup(
            String id, QuestText title, @Nullable ResourceLocation icon) {
        static final Codec<ChapterGroup> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Fields.required("id", Fields.KEY).forGetter(ChapterGroup::id),
                        Fields.required("title", QuestText.CODEC).forGetter(ChapterGroup::title),
                        Fields.optional("icon", ResourceLocation.CODEC)
                                .forGetter(group -> Optional.ofNullable(group.icon)))
                .apply(instance, (id, title, icon) -> new ChapterGroup(id, title, icon.orElse(null))));
    }
}
