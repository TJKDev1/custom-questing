package io.github.tjkdev1.customquesting.progress;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;

// Claims belong to the player, not the team, so they follow the player across team changes.
public final class PlayerClaims {
    private final ProgressStore store;
    final ObjectOpenHashSet<RewardKey> claimed = new ObjectOpenHashSet<>();

    PlayerClaims(ProgressStore store) {
        this.store = store;
    }

    public boolean isClaimed(RewardKey reward) {
        return claimed.contains(reward);
    }

    // Returns false if the player had already claimed the reward.
    public boolean claim(RewardKey reward) {
        if (!claimed.add(reward)) {
            return false;
        }
        store.setDirty();
        return true;
    }

    public void unclaim(RewardKey reward) {
        if (claimed.remove(reward)) {
            store.setDirty();
        }
    }
}
