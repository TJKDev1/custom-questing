package io.github.tjkdev1.customquesting.team;

import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Moves progress when teams change, by the rules in docs/DESIGN.md#progress-and-teams. Reward claims belong to the
// player, so none of these touch them.
public final class TeamChanges {
    // The team mods with an integration, in the order docs/DESIGN.md#progress-and-teams gives for when more than one
    // is installed. The first one installed provides the teams.
    static final List<String> TEAM_MODS = List.of("ftbteams", "openpartiesandclaims", "argonauts");

    private static final Logger LOGGER = LoggerFactory.getLogger(TeamChanges.class);

    // Read and written on the server thread only, after the integrations register at startup. A function of the
    // server, because a team mod may reach its teams only through the server.
    private static final Set<String> installed = new HashSet<>();
    private static Function<MinecraftServer, TeamProvider> provider = server -> new TeamsOfOne();
    private static @Nullable String activeMod;
    private static boolean reportedIgnored;

    private final ProgressStore store;
    private final TeamProvider teams;

    TeamChanges(ProgressStore store, TeamProvider teams) {
        this.store = store;
        this.teams = teams;
    }

    public static TeamChanges of(MinecraftServer server) {
        if (!reportedIgnored && installed.size() > 1) {
            reportedIgnored = true;
            LOGGER.warn("Quest progress follows the teams of {} and ignores those of {}", activeMod, ignoredMods());
        }
        return new TeamChanges(ProgressStore.get(server), provider.apply(server));
    }

    // A team mod's integration calls this when it registers. Only the active mod's integration reports changes; see
    // isActive.
    public static void useModProvider(String modId, Function<MinecraftServer, TeamProvider> teams) {
        if (!TEAM_MODS.contains(modId)) {
            throw new IllegalArgumentException(modId + " isn't in TeamChanges.TEAM_MODS");
        }
        installed.add(modId);
        if (activeMod(installed).equals(modId)) {
            activeMod = modId;
            provider = teams;
        }
    }

    public static boolean isActive(String modId) {
        return modId.equals(activeMod);
    }

    static String activeMod(Collection<String> installedMods) {
        return installedMods.stream()
                .min(Comparator.comparingInt(TEAM_MODS::indexOf))
                .orElseThrow();
    }

    static List<String> ignoredMods() {
        return installed.stream()
                .filter(modId -> !modId.equals(activeMod))
                .sorted(Comparator.comparingInt(TEAM_MODS::indexOf))
                .toList();
    }

    // Forgets the registered team mods, so each unit test starts with none and a GameTest can register them again.
    public static void reset() {
        installed.clear();
        provider = server -> new TeamsOfOne();
        activeMod = null;
        reportedIgnored = false;
    }

    // Replaces the provider without changing which team mod is active. Returns the previous one.
    public static Function<MinecraftServer, TeamProvider> useProvider(Function<MinecraftServer, TeamProvider> teams) {
        Function<MinecraftServer, TeamProvider> previous = provider;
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
