package io.github.tjkdev1.customquesting.gametest;

import com.mojang.authlib.GameProfile;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.RewardKey;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import io.github.tjkdev1.customquesting.team.TeamProvider;
import io.github.tjkdev1.customquesting.team.TeamsOfOne;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// Each loader registers these through a @GameTestGenerator method and passes its empty structure.
public final class TeamGameTests {
    // The test swaps the server's team provider, so it runs in a batch of its own and puts the previous one back.
    private static final String BATCH = "customquesting_teams";
    private static final ResourceLocation QUEST =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest/team");
    private static final ResourceLocation OTHER_QUEST =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest/team_other");
    private static final RewardKey REWARD = new RewardKey(QUEST, "reward");

    private TeamGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(new TestFunction(
                BATCH,
                "team.teamchangesmoveprogress",
                emptyStructure,
                200,
                0L,
                true,
                TeamGameTests::teamChangesMoveProgress));
    }

    // Logs in through PlayerList, so each loader's login listener runs.
    private static void teamChangesMoveProgress(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ProgressStore store = ProgressStore.get(server);
        GameProfile profile = new GameProfile(UUID.randomUUID(), "test-player");
        UUID player = profile.getId();
        UUID team = UUID.randomUUID();
        UUID otherTeam = UUID.randomUUID();
        MapTeams teams = new MapTeams();
        teams.put(player, team);
        Function<MinecraftServer, TeamProvider> previous = TeamChanges.useProvider(unused -> teams);
        try {
            ServerPlayer joined = TestPlayers.join(server, profile);
            helper.assertValueEqual(store.lastTeam(player), Optional.of(team), "the team recorded on login");
            store.team(team).add(QUEST, "count", 2);
            store.claims(player).claim(REWARD);
            store.team(otherTeam).add(QUEST, "count", 5);
            store.team(otherTeam).complete(OTHER_QUEST);

            TeamChanges.of(server).merged(otherTeam, team);
            helper.assertValueEqual(store.team(team).count(QUEST, "count"), 5L, "the merged count");
            helper.assertTrue(store.team(team).isComplete(OTHER_QUEST), "Expected the merged quest complete");

            teams.put(player, player);
            TeamChanges.of(server).left(player, team);
            helper.assertValueEqual(store.team(player).count(QUEST, "count"), 5L, "the count copied on leave");
            helper.assertValueEqual(store.lastTeam(player), Optional.of(player), "the team after leaving");

            teams.put(player, team);
            TeamChanges.of(server).joined(player, team);
            store.team(team).add(QUEST, "count", 1);
            helper.assertValueEqual(store.team(player).count(QUEST, "count"), 5L, "the count left behind on join");
            TestPlayers.leave(joined);

            TeamChanges.useProvider(unused -> new TeamsOfOne());
            ServerPlayer rejoined = TestPlayers.join(server, profile);
            helper.assertValueEqual(
                    store.team(player).count(QUEST, "count"), 6L, "the count copied when the team mod is gone");
            helper.assertValueEqual(store.lastTeam(player), Optional.of(player), "the team without a team mod");
            helper.assertTrue(store.claims(player).isClaimed(REWARD), "Expected the claim to stay with the player");
            TestPlayers.leave(rejoined);
        } finally {
            TeamChanges.useProvider(previous);
        }
        helper.succeed();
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
