package io.github.tjkdev1.customquesting.compat.argonauts;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import earth.terrarium.argonauts.api.teams.guild.Guild;
import earth.terrarium.argonauts.api.teams.guild.GuildApi;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.TeamProviderGameTests;
import io.github.tjkdev1.customquesting.gametest.TestPlayers;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import io.github.tjkdev1.customquesting.team.TeamsOfOne;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// Each loader registers these only when Argonauts is loaded. Players change guilds through Argonauts' commands, which
// find players by name, so each test player has a name of its own.
public final class ArgonautsGameTests extends TeamProviderGameTests {
    private static final String BATCH = "customquesting_argonauts";
    // The test makes another team mod the active one, so it runs in a batch of its own and makes Argonauts active
    // again.
    private static final String INACTIVE_BATCH = "customquesting_argonauts_inactive";
    private static final ResourceLocation QUEST =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest/argonauts");

    public List<TestFunction> create(String emptyStructure) {
        List<TestFunction> tests = new ArrayList<>(create(BATCH, emptyStructure));
        tests.add(new TestFunction(
                BATCH,
                BATCH + ".disbandcopiesprogresstomembers",
                emptyStructure,
                200,
                0L,
                true,
                ArgonautsGameTests::disbandCopiesProgressToMembers));
        tests.add(new TestFunction(
                BATCH,
                BATCH + ".guildmembersleaveoutinvitedplayers",
                emptyStructure,
                200,
                0L,
                true,
                ArgonautsGameTests::guildMembersLeaveOutInvitedPlayers));
        tests.add(new TestFunction(
                INACTIVE_BATCH,
                INACTIVE_BATCH + ".guildsmovenoprogresswhenanotherteammodisactive",
                emptyStructure,
                200,
                0L,
                true,
                ArgonautsGameTests::guildsMoveNoProgressWhenAnotherTeamModIsActive));
        return tests;
    }

    @Override
    protected UUID createTeam(ServerPlayer owner) {
        run(owner, "guild create");
        return guild(owner).id();
    }

    @Override
    protected void join(ServerPlayer player, UUID team) {
        Guild guild = GuildApi.API.get(player.serverLevel(), team).orElseThrow();
        ServerPlayer owner = player.server.getPlayerList().getPlayer(guild.getOwner());
        if (owner == null) {
            throw new IllegalStateException(
                    "The owner of guild " + team + " isn't online to invite " + player.getUUID());
        }
        run(owner, "guild invite " + player.getGameProfile().getName());
        run(player, "guild join " + owner.getGameProfile().getName());
    }

    @Override
    protected void leave(ServerPlayer player) {
        run(player, "guild leave");
    }

    // A new guild starts with its creator's progress. Disbanding it gives each member a copy. An invited player who
    // never joined stays in their team of one, on login too, and keeps their own progress.
    private static void disbandCopiesProgressToMembers(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ProgressStore store = ProgressStore.get(server);
        ServerPlayer owner = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "guildmaster"));
        ServerPlayer member = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "recruit"));
        ServerPlayer invited = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "guest"));
        try {
            store.team(owner.getUUID()).add(QUEST, "count", 3);
            store.team(invited.getUUID()).add(QUEST, "count", 1);
            run(owner, "guild create");
            UUID guild = guild(owner).id();
            helper.assertValueEqual(store.team(guild).count(QUEST, "count"), 3L, "the new guild's count");
            run(owner, "guild invite recruit");
            run(member, "guild join guildmaster");
            run(owner, "guild invite guest");
            helper.assertValueEqual(
                    TeamChanges.of(server).loggedIn(invited.getUUID()),
                    invited.getUUID(),
                    "the invited player's team on login");

            run(owner, "guild disband");
            helper.assertValueEqual(store.team(owner.getUUID()).count(QUEST, "count"), 3L, "the owner's copy");
            helper.assertValueEqual(store.team(member.getUUID()).count(QUEST, "count"), 3L, "the member's copy");
            helper.assertValueEqual(store.team(invited.getUUID()).count(QUEST, "count"), 1L, "the invited count");
            helper.assertValueEqual(
                    store.lastTeam(invited.getUUID()), Optional.of(invited.getUUID()), "the invited player's team");
        } finally {
            TestPlayers.leave(owner);
            TestPlayers.leave(member);
            TestPlayers.leave(invited);
        }
        helper.succeed();
    }

    // Only members and the owner are a guild's members. A player outside a guild is a team of one. An id the progress
    // store doesn't know as a player, such as a disbanded guild's, has no members.
    private static void guildMembersLeaveOutInvitedPlayers(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer owner = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "founder"));
        ServerPlayer invited = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "visitor"));
        UUID ownerId = owner.getUUID();
        UUID invitedId = invited.getUUID();
        try {
            GuildTeams teams = new GuildTeams(server.overworld());
            helper.assertValueEqual(teams.members(ownerId), Set.of(ownerId), "the members of a player outside a guild");
            helper.assertValueEqual(teams.members(UUID.randomUUID()), Set.of(), "the members of an unknown id");
            run(owner, "guild create");
            UUID guild = guild(owner).id();
            run(owner, "guild invite visitor");
            helper.assertValueEqual(teams.members(guild), Set.of(ownerId), "the members of the guild");
            helper.assertValueEqual(teams.team(invitedId), invitedId, "the invited player's team");
            helper.assertValueEqual(teams.members(ownerId), Set.of(), "the members of the owner's team of one");
            run(owner, "guild disband");
            helper.assertValueEqual(teams.members(guild), Set.of(), "the members of the disbanded guild");
            helper.assertValueEqual(teams.members(ownerId), Set.of(ownerId), "the owner's team of one after disband");
        } finally {
            TestPlayers.leave(owner);
            TestPlayers.leave(invited);
        }
        helper.succeed();
    }

    // With FTB Teams installed too, FTB Teams provides the teams, and creating or disbanding a guild leaves progress
    // where it is.
    private static void guildsMoveNoProgressWhenAnotherTeamModIsActive(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ProgressStore store = ProgressStore.get(server);
        ServerPlayer owner = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "outsider"));
        TeamChanges.useModProvider("ftbteams", unused -> new TeamsOfOne());
        try {
            store.team(owner.getUUID()).add(QUEST, "count", 2);
            run(owner, "guild create");
            UUID guild = guild(owner).id();
            helper.assertValueEqual(store.team(guild).count(QUEST, "count"), 0L, "the new guild's count");
            helper.assertValueEqual(
                    store.lastTeam(owner.getUUID()), Optional.of(owner.getUUID()), "the owner's team after create");

            run(owner, "guild disband");
            helper.assertValueEqual(store.team(owner.getUUID()).count(QUEST, "count"), 2L, "the owner's count");
            helper.assertValueEqual(
                    store.lastTeam(owner.getUUID()), Optional.of(owner.getUUID()), "the owner's team after disband");
        } finally {
            TestPlayers.leave(owner);
            TeamChanges.reset();
            TeamChanges.useModProvider(ArgonautsIntegration.MOD_ID, ArgonautsIntegration::teams);
        }
        helper.succeed();
    }

    private static Guild guild(ServerPlayer player) {
        return GuildApi.API.getPlayerGuild(player).orElseThrow();
    }

    private static void run(ServerPlayer player, String command) {
        try {
            player.server.getCommands().getDispatcher().execute(command, player.createCommandSourceStack());
        } catch (CommandSyntaxException e) {
            throw new GameTestAssertException(
                    "/" + command + " failed for " + player.getGameProfile().getName() + ": " + e.getMessage());
        }
    }
}
