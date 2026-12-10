package io.github.tjkdev1.customquesting.resource;

import io.github.tjkdev1.customquesting.quest.ItemFilter;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

// The player's main inventory, armor and offhand: the slots vanilla's inventory_changed trigger reads.
final class InventoryStore implements Store<ItemFilter> {
    @Override
    public long count(ServerPlayer player, ItemFilter filter) {
        return extract(player, filter, Long.MAX_VALUE, true);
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
