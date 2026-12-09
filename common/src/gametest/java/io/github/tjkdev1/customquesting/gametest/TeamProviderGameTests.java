package io.github.tjkdev1.customquesting.gametest;

import com.mojang.authlib.GameProfile;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// The contract tests every TeamProvider integration passes; see docs/COMPAT.md#contract-tests. A subclass changes
// teams through its mod, and the tests check what the integration reported. A login reads the provider's team.
public abstract class TeamProviderGameTests {
    private static final ResourceLocation QUEST =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest/team_provider");

    // Returns the id of a new team with the owner in it.
    protected abstract UUID createTeam(ServerPlayer owner);

    protected abstract void join(ServerPlayer player, UUID team);

    protected abstract void leave(ServerPlayer player);

    public List<TestFunction> create(String batch, String emptyStructure) {
        return List.of(new TestFunction(
                batch,
                batch + ".joinandleavemoveprogress",
                emptyStructure,
                200,
                0L,
                true,
                this::joinAndLeaveMoveProgress));
    }

    private void joinAndLeaveMoveProgress(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ProgressStore store = ProgressStore.get(server);
        ServerPlayer owner = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "owner"));
        ServerPlayer member = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "member"));
        UUID memberId = member.getUUID();
        try {
            UUID team = createTeam(owner);
            helper.assertValueEqual(store.lastTeam(owner.getUUID()), Optional.of(team), "the owner's team");
            store.team(memberId).add(QUEST, "count", 1);

            join(member, team);
            helper.assertValueEqual(store.lastTeam(memberId), Optional.of(team), "the team after joining");
            helper.assertValueEqual(
                    TeamChanges.of(server).loggedIn(memberId), team, "the provider's team after joining");
            store.team(team).add(QUEST, "count", 2);
            helper.assertValueEqual(store.team(memberId).count(QUEST, "count"), 1L, "the count left behind on join");

            leave(member);
            helper.assertValueEqual(store.lastTeam(memberId), Optional.of(memberId), "the team after leaving");
            helper.assertValueEqual(
                    TeamChanges.of(server).loggedIn(memberId), memberId, "the provider's team after leaving");
            helper.assertValueEqual(store.team(memberId).count(QUEST, "count"), 2L, "the count copied on leave");
        } finally {
            TestPlayers.leave(owner);
            TestPlayers.leave(member);
        }
        helper.succeed();
    }
}
