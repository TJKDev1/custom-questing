package io.github.tjkdev1.customquesting.team;

import java.util.Set;
import java.util.UUID;

// A team of one has the player's UUID as its id.
public final class TeamsOfOne implements TeamProvider {
    @Override
    public UUID team(UUID player) {
        return player;
    }

    @Override
    public Set<UUID> members(UUID team) {
        return Set.of(team);
    }
}
