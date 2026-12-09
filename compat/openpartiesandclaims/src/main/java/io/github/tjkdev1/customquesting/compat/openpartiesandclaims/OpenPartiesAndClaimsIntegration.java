package io.github.tjkdev1.customquesting.compat.openpartiesandclaims;

import io.github.tjkdev1.customquesting.compat.Integration;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.Optional;
import java.util.UUID;
import xaero.pac.common.server.parties.party.PartyManager;
import xaero.pac.common.server.parties.party.api.IServerPartyAPI;

// A player is in at most one Open Parties and Claims party, and in a team of one outside it. Parties never merge.
// PartyManagerMixin reports every change, because the mod has no event for them.
public final class OpenPartiesAndClaimsIntegration implements Integration {
    static final String MOD_ID = "openpartiesandclaims";

    @Override
    public void register() {
        TeamChanges.useModProvider(MOD_ID, PartyTeams::new);
    }

    // A player added to a party they own is creating it, and it starts with their progress. Loading the saved parties
    // adds every member too, before the manager is loaded.
    public static void added(PartyManager manager, IServerPartyAPI party, UUID player) {
        if (!TeamChanges.isActive(MOD_ID) || !manager.isLoaded()) {
            return;
        }
        TeamChanges changes = TeamChanges.of(manager.getServer());
        if (party.getOwner().getUUID().equals(player)) {
            changes.merged(player, party.getId());
        } else {
            changes.joined(player, party.getId());
        }
    }

    // The mod calls this again for members it already removed while it clears a removed party, and for players whose
    // saved data puts them in another party. Only a player whose last team was this party leaves it.
    public static void removed(PartyManager manager, IServerPartyAPI party, UUID player) {
        if (!TeamChanges.isActive(MOD_ID) || !manager.isLoaded()) {
            return;
        }
        UUID team = party.getId();
        if (ProgressStore.get(manager.getServer()).lastTeam(player).equals(Optional.of(team))) {
            TeamChanges.of(manager.getServer()).left(player, team);
        }
    }
}
