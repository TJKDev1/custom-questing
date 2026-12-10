package io.github.tjkdev1.customquesting.compat.openpartiesandclaims;

import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.team.TeamProvider;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.server.MinecraftServer;
import xaero.pac.common.parties.party.member.api.IPartyMemberAPI;
import xaero.pac.common.server.api.OpenPACServerAPI;
import xaero.pac.common.server.parties.party.api.IPartyManagerAPI;
import xaero.pac.common.server.parties.party.api.IServerPartyAPI;

// One server's parties. The mod's API reaches them only through the server.
record PartyTeams(MinecraftServer server) implements TeamProvider {
    @Override
    public UUID team(UUID player) {
        IServerPartyAPI party = parties().getPartyByMember(player);
        return party == null ? player : party.getId();
    }

    // An id that isn't a party's is a player's team of one, if the progress store knows the player and they're in no
    // party. A removed party's id has no members.
    @Override
    public Set<UUID> members(UUID team) {
        IServerPartyAPI party = parties().getPartyById(team);
        if (party != null) {
            return party.getMemberInfoStream().map(IPartyMemberAPI::getUUID).collect(Collectors.toUnmodifiableSet());
        }
        return parties().getPartyByMember(team) == null
                        && ProgressStore.get(server).lastTeam(team).isPresent()
                ? Set.of(team)
                : Set.of();
    }

    private IPartyManagerAPI parties() {
        return OpenPACServerAPI.get(server).getPartyManager();
    }
}
