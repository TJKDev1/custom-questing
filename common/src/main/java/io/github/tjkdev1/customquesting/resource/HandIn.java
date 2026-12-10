package io.github.tjkdev1.customquesting.resource;

import java.util.List;

// Takes an amount from a player's stores, all or nothing. Runs on the server thread, so nothing changes between
// simulating and committing.
public final class HandIn {
    private HandIn() {}

    // Simulates taking from the sources in order, and takes for real only if together they hold amount. Returns what
    // it took: amount or 0.
    public static long take(List<? extends Source> sources, long amount) {
        long available = 0;
        for (int i = 0; i < sources.size() && available < amount; i++) {
            available += sources.get(i).extract(amount - available, true);
        }
        if (available < amount) {
            return 0;
        }
        long taken = 0;
        for (int i = 0; i < sources.size() && taken < amount; i++) {
            taken += sources.get(i).extract(amount - taken, false);
        }
        if (taken != amount) {
            throw new IllegalStateException("The stores took " + taken + " of " + amount + " after a simulation found "
                    + available + "; a store took a different amount than it simulated");
        }
        return taken;
    }

    // One store, with the player and filter it takes for.
    @FunctionalInterface
    public interface Source {
        // Returns how much it took, or with simulate how much it would take, which is never more than amount.
        long extract(long amount, boolean simulate);
    }
}
