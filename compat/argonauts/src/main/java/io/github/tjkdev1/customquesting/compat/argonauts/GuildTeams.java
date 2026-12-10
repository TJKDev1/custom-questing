package io.github.tjkdev1.customquesting.compat.argonauts;

import earth.terrarium.argonauts.api.teams.guild.Guild;
import earth.terrarium.argonauts.api.teams.guild.GuildApi;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.team.TeamProvider;
import java.util.Map;
import java.util.Optional;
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

    // Invited players, allies and fake players are in guild.members() too, but aren't members. An id that isn't a
    // guild's is a player's team of one, if the progress store knows the player and they're in no guild. A disbanded
    // guild's id has no members.
    @Override
    public Set<UUID> members(UUID team) {
        Optional<Guild> guild = GuildApi.API.get(level, team);
        if (guild.isPresent()) {
            return guild.get().members().entrySet().stream()
                    .filter(member -> member.getValue().status().isMember())
                    .map(Map.Entry::getKey)
                    .collect(Collectors.toUnmodifiableSet());
        }
        return GuildApi.API.getPlayerGuild(level, team).isEmpty()
                        && ProgressStore.get(level.getServer()).lastTeam(team).isPresent()
                ? Set.of(team)
                : Set.of();
    }
}
