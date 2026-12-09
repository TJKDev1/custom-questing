package io.github.tjkdev1.customquesting.compat.ftbteams;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.TeamProviderGameTests;
import io.github.tjkdev1.customquesting.gametest.TestPlayers;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// Each loader registers these only when FTB Teams is loaded. Players change teams through FTB Teams' commands.
public final class FtbTeamsGameTests extends TeamProviderGameTests {
    private static final String BATCH = "customquesting_ftbteams";
    private static final ResourceLocation QUEST =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest/ftbteams");

    public List<TestFunction> create(String emptyStructure) {
        List<TestFunction> tests = new ArrayList<>(create(BATCH, emptyStructure));
        tests.add(new TestFunction(
                BATCH,
                BATCH + ".newpartystartswithownersprogress",
                emptyStructure,
                200,
                0L,
                true,
                FtbTeamsGameTests::newPartyStartsWithOwnersProgress));
        tests.add(new TestFunction(
                BATCH,
                BATCH + ".unknownplayerisateamofone",
                emptyStructure,
                20,
                0L,
                true,
                FtbTeamsGameTests::unknownPlayerIsATeamOfOne));
        return tests;
    }

    @Override
    protected UUID createTeam(ServerPlayer owner) {
        run(owner, "ftbteams party create");
        return party(owner).getId();
    }

    @Override
    protected void join(ServerPlayer player, UUID team) {
        Team party = FTBTeamsAPI.api().getManager().getTeamByID(team).orElseThrow();
        ServerPlayer owner = player.server.getPlayerList().getPlayer(party.getOwner());
        if (owner == null) {
            throw new IllegalStateException(
                    "The owner of party " + team + " isn't online to invite " + player.getUUID());
        }
        // A name would need the profile cache, which a GameTest server doesn't have, and a selector needs level 2.
        run(
                owner.createCommandSourceStack().withPermission(Commands.LEVEL_GAMEMASTERS),
                "ftbteams party invite @a[name=" + player.getGameProfile().getName() + "]");
        run(player, "ftbteams party join " + party.getShortName());
    }

    @Override
    protected void leave(ServerPlayer player) {
        run(player, "ftbteams party leave");
    }

    private static void newPartyStartsWithOwnersProgress(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ProgressStore store = ProgressStore.get(server);
        ServerPlayer owner = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "creator"));
        try {
            store.team(owner.getUUID()).add(QUEST, "count", 3);
            run(owner, "ftbteams party create");
            helper.assertValueEqual(
                    store.team(party(owner).getId()).count(QUEST, "count"), 3L, "the new party's count");
            run(owner, "ftbteams party leave");
            helper.assertValueEqual(store.team(owner.getUUID()).count(QUEST, "count"), 3L, "the count copied on leave");
        } finally {
            TestPlayers.leave(owner);
        }
        helper.succeed();
    }

    // A player who hasn't logged in since FTB Teams was installed has no FTB Teams team.
    private static void unknownPlayerIsATeamOfOne(GameTestHelper helper) {
        UUID player = UUID.randomUUID();
        FtbTeamsIntegration teams = new FtbTeamsIntegration();
        helper.assertValueEqual(teams.team(player), player, "the team of a player FTB Teams doesn't know");
        helper.assertValueEqual(teams.members(player), Set.of(player), "the members of that player's team");
        helper.succeed();
    }

    private static Team party(ServerPlayer player) {
        return FTBTeamsAPI.api()
                .getManager()
                .getTeamForPlayerID(player.getUUID())
                .orElseThrow();
    }

    private static void run(ServerPlayer player, String command) {
        run(player.createCommandSourceStack(), command);
    }

    private static void run(CommandSourceStack source, String command) {
        try {
            source.getServer().getCommands().getDispatcher().execute(command, source);
        } catch (CommandSyntaxException e) {
            throw new GameTestAssertException(
                    "/" + command + " failed for " + source.getTextName() + ": " + e.getMessage());
        }
    }
}
