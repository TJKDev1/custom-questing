package io.github.tjkdev1.customquesting.resource;

import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.quest.ItemFilter;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

// The player's main inventory, armor and offhand: the slots vanilla's inventory_changed trigger reads.
final class InventoryStore implements Store<ItemFilter> {
    // Runs at the end of each tick in which the player's inventory changed, for every item task without consume
    // started for them. InventoryStoreBenchmark measures count(Inventory, ItemFilter), which does the work.
    @Override
    @HotPath
    public long count(ServerPlayer player, ItemFilter filter) {
        return count(player.getInventory(), filter);
    }

    // Reads the three lists getItem reads, because getItem allocates an iterator for each slot.
    @HotPath
    static long count(Inventory inventory, ItemFilter filter) {
        return count(inventory.items, filter) + count(inventory.armor, filter) + count(inventory.offhand, filter);
    }

    @HotPath
    private static long count(List<ItemStack> stacks, ItemFilter filter) {
        long held = 0;
        for (int i = 0; i < stacks.size(); i++) {
            ItemStack stack = stacks.get(i);
            if (!stack.isEmpty() && filter.test(stack)) {
                held += stack.getCount();
            }
        }
        return held;
    }

    @Override
    public long extract(ServerPlayer player, ItemFilter filter, long amount, boolean simulate) {
        Inventory inventory = player.getInventory();
        long taken = 0;
        for (int slot = 0; slot < inventory.getContainerSize() && taken < amount; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty() && filter.test(stack)) {
                int count = (int) Math.min(stack.getCount(), amount - taken);
                if (!simulate) {
                    stack.shrink(count);
                }
                taken += count;
            }
        }
        if (!simulate && taken > 0) {
            inventory.setChanged();
        }
        return taken;
    }
}
