package io.github.tjkdev1.customquesting.resource;

import net.minecraft.server.level.ServerPlayer;

// Where a player keeps a resource, such as the inventory. Runs on the server thread. See
// docs/COMPAT.md#resources-and-stores.
public interface Store<F> {
    long count(ServerPlayer player, F filter);

    // Returns how much it took, or with simulate how much it would take, which is never more than amount.
    long extract(ServerPlayer player, F filter, long amount, boolean simulate);
}
