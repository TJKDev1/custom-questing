package io.github.tjkdev1.customquesting.team;

import java.util.Set;
import java.util.UUID;

// Where players' teams come from. A team mod's integration implements it and reports its team changes through
// TeamChanges. Without one, every player is in a team of one. It moves to ..api.. with the first team mod integration.
public interface TeamProvider {
    UUID team(UUID player);

    Set<UUID> members(UUID team);
}
