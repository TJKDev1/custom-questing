package io.github.tjkdev1.customquesting.resource;

import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.ItemFilter;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import org.jspecify.annotations.Nullable;

// A kind of thing a player has an amount of. stores holds the stores for it by the ids a task's from field lists.
public record ResourceType<F>(MapCodec<F> filter, Map<ResourceLocation, Store<F>> stores) {
    // A file writes the inventory store as "inventory", which ResourceLocation.CODEC reads as minecraft:inventory.
    public static final ResourceLocation INVENTORY = ResourceLocation.withDefaultNamespace("inventory");
    public static final ResourceLocation LEVELS = ResourceLocation.withDefaultNamespace("levels");
    public static final ResourceType<ItemFilter> ITEM =
            new ResourceType<>(Fields.required("item", ItemFilter.CODEC), Map.of(INVENTORY, new InventoryStore()));
    public static final ResourceType<Unit> XP =
            new ResourceType<>(MapCodec.unit(Unit.INSTANCE), Map.of(LEVELS, new LevelStore()));

    // A store nobody registered, such as one from a mod that isn't installed, holds nothing.
    public @Nullable Store<F> store(ResourceLocation id) {
        return stores.get(id);
    }
}
