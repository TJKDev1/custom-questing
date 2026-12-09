package io.github.tjkdev1.customquesting.compat.ftbteams;

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.event.PlayerChangedTeamEvent;
import dev.ftb.mods.ftbteams.api.event.TeamEvent;
import io.github.tjkdev1.customquesting.compat.Integration;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import io.github.tjkdev1.customquesting.team.TeamProvider;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// FTB Teams gives each player a player team whose id is the player's UUID, as a team of one has, and moves players
// between it and one party at a time. It has no merges.
public final class FtbTeamsIntegration implements Integration, TeamProvider {
    @Override
    public void register() {
        TeamChanges.useModProvider("ftbteams", server -> this);
        TeamEvent.PLAYER_CHANGED.register(FtbTeamsIntegration::changed);
    }

    @Override
    public UUID team(UUID player) {
        return FTBTeamsAPI.api()
                .getManager()
                .getTeamForPlayerID(player)
                .map(Team::getId)
                .orElse(player);
    }

    @Override
    public Set<UUID> members(UUID team) {
        return FTBTeamsAPI.api()
                .getManager()
                .getTeamByID(team)
                .map(Team::getMembers)
                .orElse(Set.of(team));
    }

    // A player who creates a party is its owner, and the party starts with their progress. A player with no previous
    // team got their player team on their first login. Another team mod's teams may be the ones in use.
    private static void changed(PlayerChangedTeamEvent event) {
        Optional<Team> previous = event.getPreviousTeam();
        if (previous.isEmpty() || !TeamChanges.isActive("ftbteams")) {
            return;
        }
        TeamChanges changes = TeamChanges.of(FTBTeamsAPI.api().getManager().getServer());
        UUID player = event.getPlayerId();
        Team team = event.getTeam();
        if (!previous.get().isPlayerTeam()) {
            changes.left(player, previous.get().getId());
        } else if (team.getOwner().equals(player)) {
            changes.merged(player, team.getId());
        } else {
            changes.joined(player, team.getId());
        }
    }
}
