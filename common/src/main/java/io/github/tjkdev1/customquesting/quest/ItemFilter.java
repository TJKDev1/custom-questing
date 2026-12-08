package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.advancements.critereon.ItemSubPredicate;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPredicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

public record ItemFilter(
        @Nullable Holder<Item> id,
        @Nullable TagKey<Item> tag,
        DataComponentPredicate components,
        @Nullable ItemPredicate predicate) {
    public static final Codec<ItemFilter> CODEC = Fields.validate(
            RecordCodecBuilder.<ItemFilter>create(instance -> instance.group(
                            Fields.optional("id", ItemStack.ITEM_NON_AIR_CODEC)
                                    .forGetter(filter -> Optional.ofNullable(filter.id)),
                            Fields.optional("tag", TagKey.codec(Registries.ITEM))
                                    .forGetter(filter -> Optional.ofNullable(filter.tag)),
                            Fields.optional("components", DataComponentPredicate.CODEC, DataComponentPredicate.EMPTY)
                                    .forGetter(ItemFilter::components),
                            Fields.optional("predicate", ItemPredicate.CODEC)
                                    .forGetter(filter -> Optional.ofNullable(filter.predicate)))
                    .apply(
                            instance,
                            (id, tag, components, predicate) -> new ItemFilter(
                                    id.orElse(null), tag.orElse(null), components, predicate.orElse(null)))),
            ItemFilter::validate);

    private static DataResult<ItemFilter> validate(ItemFilter filter) {
        if (filter.id != null && filter.tag != null) {
            return DataResult.error(() -> "id: set either id or tag, not both");
        }
        if (filter.id == null && filter.tag == null && filter.predicate == null) {
            return DataResult.error(() -> "id: missing; set id, tag or predicate");
        }
        return DataResult.success(filter);
    }

    // Runs per event for every task on a team's frontier, so it allocates nothing.
    public boolean test(ItemStack stack) {
        return (id == null || stack.is(id))
                && (tag == null || stack.is(tag))
                && (components.alwaysMatches() || components.test(stack))
                && (predicate == null || matches(predicate, stack));
    }

    // ItemPredicate.test, except that it skips empty components and sub-predicates. Iterating them allocates an
    // iterator on every call unless escape analysis removes it: DataComponentPredicate.EMPTY holds List.of(), and
    // decoded and built predicates hold Map.of() or Guava's ImmutableMap. Being a copy, it misses other mods' mixins
    // on ItemPredicate.test, and the 26.x port has to compare it with vanilla again.
    public static boolean matches(ItemPredicate predicate, ItemStack stack) {
        if (predicate.items().isPresent() && !stack.is(predicate.items().get())) {
            return false;
        }
        if (!predicate.count().matches(stack.getCount())) {
            return false;
        }
        if (!predicate.components().alwaysMatches() && !predicate.components().test(stack)) {
            return false;
        }
        if (predicate.subPredicates().isEmpty()) {
            return true;
        }
        for (ItemSubPredicate subPredicate : predicate.subPredicates().values()) {
            if (!subPredicate.matches(stack)) {
                return false;
            }
        }
        return true;
    }
}
