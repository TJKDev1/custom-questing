package io.github.tjkdev1.customquesting.team;

import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

// Moves progress when teams change, by the rules in docs/DESIGN.md#progress-and-teams. Reward claims belong to the
// player, so none of these touch them.
public final class TeamChanges {
    // Read and written on the server thread only.
    private static TeamProvider provider = new TeamsOfOne();

    private final ProgressStore store;
    private final TeamProvider teams;

    TeamChanges(ProgressStore store, TeamProvider teams) {
        this.store = store;
        this.teams = teams;
    }

    public static TeamChanges of(MinecraftServer server) {
        return new TeamChanges(ProgressStore.get(server), provider);
    }

    public static TeamProvider useProvider(TeamProvider teams) {
        TeamProvider previous = provider;
        provider = teams;
        return previous;
    }

    public Set<UUID> members(UUID team) {
        return teams.members(team);
    }

    public void joined(UUID player, UUID team) {
        store.join(player, team);
        QuestStates.teamChanged(store, player);
    }

    public void left(UUID player, UUID team) {
        store.leave(player, team);
        QuestStates.teamChanged(store, player);
    }

    // Call after the provider lists from's members in into.
    public void merged(UUID from, UUID into) {
        store.merge(from, into);
        for (UUID member : teams.members(into)) {
            store.join(member, into);
            QuestStates.teamChanged(store, member);
        }
    }

    // Catches changes nobody reported, such as a removed team mod: a player the provider now puts in a team of one
    // leaves the team they were last seen in, with a copy of its progress. Returns the player's team.
    public UUID loggedIn(UUID player) {
        UUID team = teams.team(player);
        Optional<UUID> last = store.lastTeam(player);
        if (team.equals(player) && last.isPresent() && !last.get().equals(player)) {
            store.leave(player, last.get());
        } else {
            store.join(player, team);
        }
        return team;
    }
}
