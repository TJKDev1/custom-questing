package io.github.tjkdev1.customquesting.compat.argonauts;

import earth.terrarium.argonauts.api.teams.guild.Guild;
import earth.terrarium.argonauts.api.teams.guild.GuildApi;
import io.github.tjkdev1.customquesting.team.TeamProvider;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.server.level.ServerLevel;

// Argonauts keeps every guild in the overworld's saved data. A player in no guild is in a team of one.
record GuildTeams(ServerLevel level) implements TeamProvider {
    @Override
    public UUID team(UUID player) {
        return GuildApi.API.getPlayerGuild(level, player).map(Guild::id).orElse(player);
    }

    @Override
    public Set<UUID> members(UUID team) {
        return GuildApi.API
                .get(level, team)
                .map(guild -> guild.members().entrySet().stream()
                        .filter(member -> member.getValue().status().isMember())
                        .map(Map.Entry::getKey)
                        .collect(Collectors.toUnmodifiableSet()))
                .orElse(Set.of(team));
    }
}
