package io.github.tjkdev1.customquesting.editor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.Util;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

// editor-data/registries.json, which format/schema/editor-data/registries.json describes: every registry's entries
// with their names in the current language, its tags, and the advancements.
public record RegistryExport(List<RegistryList> registries, List<AdvancementEntry> advancements) {
    public static final Codec<RegistryExport> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    RegistryList.CODEC.listOf().fieldOf("registries").forGetter(RegistryExport::registries),
                    AdvancementEntry.CODEC.listOf().fieldOf("advancements").forGetter(RegistryExport::advancements))
            .apply(instance, RegistryExport::new));

    public static RegistryExport of(RegistryAccess access, Collection<AdvancementHolder> advancements) {
        return new RegistryExport(
                access.registries()
                        .map(RegistryExport::list)
                        .sorted(Comparator.comparing(RegistryList::id))
                        .toList(),
                advancements.stream()
                        .map(holder -> new AdvancementEntry(
                                holder.id(),
                                holder.value()
                                        .display()
                                        .map(display -> display.getTitle().getString())
                                        .orElse(null)))
                        .sorted(Comparator.comparing(AdvancementEntry::id))
                        .toList());
    }

    private static <T> RegistryList list(RegistryAccess.RegistryEntry<T> registry) {
        ResourceKey<? extends Registry<T>> key = registry.key();
        return new RegistryList(
                key.location(),
                registry.value()
                        .holders()
                        .map(holder -> new Entry(
                                holder.key().location(), name(key, holder.key().location(), holder.value())))
                        .sorted(Comparator.comparing(Entry::id))
                        .toList(),
                registry.value()
                        .getTags()
                        .map(tag -> new Tag(
                                tag.getFirst().location(),
                                tag.getSecond().stream()
                                        .map(holder -> id(tag.getFirst().location(), holder))
                                        .sorted()
                                        .toList()))
                        .sorted(Comparator.comparing(Tag::id))
                        .toList());
    }

    private static @Nullable String name(
            ResourceKey<? extends Registry<?>> registry, ResourceLocation id, Object value) {
        return switch (value) {
            case Item item -> item.getDescription().getString();
            case Block block -> block.getName().getString();
            case EntityType<?> type -> type.getDescription().getString();
            case MobEffect effect -> effect.getDisplayName().getString();
            case Enchantment enchantment -> enchantment.description().getString();
            default -> translation(registry, id);
        };
    }

    // The key the game names an entry by when its type has no name method, such as biome.minecraft.plains for
    // minecraft:plains in minecraft:worldgen/biome. Most registries have no such keys, so their entries get no name.
    private static @Nullable String translation(ResourceKey<? extends Registry<?>> registry, ResourceLocation id) {
        String path = registry.location().getPath();
        String key = Util.makeDescriptionId(path.substring(path.lastIndexOf('/') + 1), id);
        Language language = Language.getInstance();
        return language.has(key) ? language.getOrDefault(key) : null;
    }

    private static <T> ResourceLocation id(ResourceLocation tag, Holder<T> holder) {
        return holder.unwrapKey()
                .orElseThrow(() -> new IllegalStateException("Tag " + tag + " holds an entry with no id"))
                .location();
    }

    public record RegistryList(ResourceLocation id, List<Entry> entries, List<Tag> tags) {
        static final Codec<RegistryList> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        ResourceLocation.CODEC.fieldOf("id").forGetter(RegistryList::id),
                        Entry.CODEC.listOf().fieldOf("entries").forGetter(RegistryList::entries),
                        Tag.CODEC.listOf().fieldOf("tags").forGetter(RegistryList::tags))
                .apply(instance, RegistryList::new));
    }

    public record Entry(ResourceLocation id, @Nullable String name) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        ResourceLocation.CODEC.fieldOf("id").forGetter(Entry::id),
                        Codec.STRING.optionalFieldOf("name").forGetter(entry -> Optional.ofNullable(entry.name)))
                .apply(instance, (id, name) -> new Entry(id, name.orElse(null))));
    }

    public record Tag(ResourceLocation id, List<ResourceLocation> entries) {
        static final Codec<Tag> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        ResourceLocation.CODEC.fieldOf("id").forGetter(Tag::id),
                        ResourceLocation.CODEC.listOf().fieldOf("entries").forGetter(Tag::entries))
                .apply(instance, Tag::new));
    }

    public record AdvancementEntry(
            ResourceLocation id, @Nullable String title) {
        static final Codec<AdvancementEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        ResourceLocation.CODEC.fieldOf("id").forGetter(AdvancementEntry::id),
                        Codec.STRING.optionalFieldOf("title").forGetter(entry -> Optional.ofNullable(entry.title)))
                .apply(instance, (id, title) -> new AdvancementEntry(id, title.orElse(null))));
    }
}
