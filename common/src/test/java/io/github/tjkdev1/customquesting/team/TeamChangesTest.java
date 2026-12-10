package io.github.tjkdev1.customquesting.team;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.RewardKey;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TeamChangesTest {
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TEAM = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID OTHER_PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final ResourceLocation QUEST = ResourceLocation.parse("examplepack:getting_started/iron");
    private static final RewardKey TORCHES = new RewardKey(QUEST, "torches");

    private final MapTeams teams = new MapTeams();
    private final ProgressStore store = new ProgressStore();
    private final TeamChanges changes = new TeamChanges(store, teams);

    @BeforeEach
    void forgetTeamMods() {
        TeamChanges.reset();
    }

    @Test
    void firstInstalledTeamModInTheOrderProvidesTheTeams() {
        assertEquals("ftbteams", TeamChanges.activeMod(Set.of("argonauts", "openpartiesandclaims", "ftbteams")));
        assertEquals("openpartiesandclaims", TeamChanges.activeMod(Set.of("argonauts", "openpartiesandclaims")));
        assertEquals("argonauts", TeamChanges.activeMod(Set.of("argonauts")));
    }

    @Test
    void onlyTheFirstInstalledTeamModIsActive() {
        TeamChanges.useModProvider("argonauts", server -> teams);
        assertTrue(TeamChanges.isActive("argonauts"));
        assertEquals(List.of(), TeamChanges.ignoredMods());
        TeamChanges.useModProvider("openpartiesandclaims", server -> teams);

        assertTrue(TeamChanges.isActive("openpartiesandclaims"));
        assertFalse(TeamChanges.isActive("argonauts"));
        assertThrows(IllegalArgumentException.class, () -> TeamChanges.useModProvider("examplemod", server -> teams));
    }

    @Test
    void ignoredModsFollowTheOrder() {
        TeamChanges.useModProvider("argonauts", server -> teams);
        TeamChanges.useModProvider("ftbteams", server -> teams);
        TeamChanges.useModProvider("openpartiesandclaims", server -> teams);

        assertTrue(TeamChanges.isActive("ftbteams"));
        assertEquals(List.of("openpartiesandclaims", "argonauts"), TeamChanges.ignoredMods());
    }

    @Test
    void teamOfOneIsThePlayer() {
        TeamsOfOne teamsOfOne = new TeamsOfOne();

        assertEquals(PLAYER, teamsOfOne.team(PLAYER));
        assertEquals(Set.of(PLAYER), teamsOfOne.members(PLAYER));
    }

    @Test
    void joinedAndLeftMoveThePlayer() {
        store.team(TEAM).add(QUEST, "pickaxe", 3);

        changes.joined(PLAYER, TEAM);
        assertEquals(Optional.of(TEAM), store.lastTeam(PLAYER));
        changes.left(PLAYER, TEAM);

        assertEquals(Optional.of(PLAYER), store.lastTeam(PLAYER));
        assertEquals(3, store.team(PLAYER).count(QUEST, "pickaxe"));
    }

    @Test
    void mergedMovesEveryMemberToTheRemainingTeam() {
        store.team(OTHER_TEAM).add(QUEST, "pickaxe", 3);
        changes.joined(PLAYER, TEAM);
        changes.joined(OTHER_PLAYER, OTHER_TEAM);
        teams.put(PLAYER, TEAM);
        teams.put(OTHER_PLAYER, TEAM);

        changes.merged(OTHER_TEAM, TEAM);

        assertEquals(3, store.team(TEAM).count(QUEST, "pickaxe"));
        assertEquals(Optional.of(TEAM), store.lastTeam(PLAYER));
        assertEquals(Optional.of(TEAM), store.lastTeam(OTHER_PLAYER));
    }

    @Test
    void firstLoginRecordsTheTeam() {
        teams.put(PLAYER, TEAM);

        changes.loggedIn(PLAYER);

        assertEquals(Optional.of(TEAM), store.lastTeam(PLAYER));
        assertEquals(0, store.team(PLAYER).count(QUEST, "pickaxe"));
    }

    @Test
    void loginInANewTeamJoinsIt() {
        store.team(TEAM).add(QUEST, "pickaxe", 3);
        changes.joined(PLAYER, TEAM);
        teams.put(PLAYER, OTHER_TEAM);

        changes.loggedIn(PLAYER);

        assertEquals(Optional.of(OTHER_TEAM), store.lastTeam(PLAYER));
        assertEquals(3, store.team(TEAM).count(QUEST, "pickaxe"));
        assertEquals(0, store.team(PLAYER).count(QUEST, "pickaxe"));
    }

    @Test
    void loginAfterTheTeamModIsRemovedCopiesTheLastTeam() {
        store.team(TEAM).add(QUEST, "pickaxe", 3);
        store.claims(PLAYER).claim(TORCHES);
        changes.joined(PLAYER, TEAM);
        TeamChanges withoutTeamMod = new TeamChanges(store, new TeamsOfOne());

        withoutTeamMod.loggedIn(PLAYER);

        assertEquals(Optional.of(PLAYER), store.lastTeam(PLAYER));
        assertEquals(3, store.team(PLAYER).count(QUEST, "pickaxe"));
        assertEquals(3, store.team(TEAM).count(QUEST, "pickaxe"));
        assertTrue(store.claims(PLAYER).isClaimed(TORCHES));
        store.team(TEAM).add(QUEST, "pickaxe", 1);
        withoutTeamMod.loggedIn(PLAYER);
        assertEquals(3, store.team(PLAYER).count(QUEST, "pickaxe"));
    }

    @Test
    void loginInATeamOfOneKeepsItsProgress() {
        store.team(PLAYER).add(QUEST, "pickaxe", 3);
        store.setDirty(false);

        new TeamChanges(store, new TeamsOfOne()).loggedIn(PLAYER);
        new TeamChanges(store, new TeamsOfOne()).loggedIn(PLAYER);

        assertEquals(Optional.of(PLAYER), store.lastTeam(PLAYER));
        assertEquals(3, store.team(PLAYER).count(QUEST, "pickaxe"));
        assertFalse(store.team(TEAM).isComplete(QUEST));
    }

    private static final class MapTeams implements TeamProvider {
        private final Map<UUID, UUID> teams = new HashMap<>();

        void put(UUID player, UUID team) {
            teams.put(player, team);
        }

        @Override
        public UUID team(UUID player) {
            return teams.getOrDefault(player, player);
        }

        @Override
        public Set<UUID> members(UUID team) {
            Set<UUID> members = new HashSet<>();
            for (Map.Entry<UUID, UUID> player : teams.entrySet()) {
                if (player.getValue().equals(team)) {
                    members.add(player.getKey());
                }
            }
            return members;
        }
    }
}
