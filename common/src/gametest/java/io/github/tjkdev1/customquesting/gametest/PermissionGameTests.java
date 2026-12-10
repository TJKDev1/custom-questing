package io.github.tjkdev1.customquesting.gametest;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;

// Each loader registers these through a @GameTestGenerator method and passes the id of its own empty structure. With
// no permissions mod answering, the source's permission level decides. On Fabric, these run through
// fabric-permissions-api in runGameTest and without it in runGameTestWithoutPermissionsApi.
public final class PermissionGameTests {
    private static final String BATCH = "customquesting";

    private PermissionGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(
                new TestFunction(
                        BATCH,
                        "permission.levelsdecidewithoutpermissionsmod",
                        emptyStructure,
                        100,
                        0L,
                        true,
                        PermissionGameTests::levelsDecideWithoutPermissionsMod),
                new TestFunction(
                        BATCH,
                        "permission.consolegetsgamemasternodes",
                        emptyStructure,
                        100,
                        0L,
                        true,
                        PermissionGameTests::consoleGetsGamemasterNodes),
                new TestFunction(
                        BATCH,
                        "permission.reloadneedseditnode",
                        emptyStructure,
                        100,
                        0L,
                        true,
                        PermissionGameTests::reloadNeedsEditNode),
                new TestFunction(
                        BATCH,
                        "permission.importneedseditnode",
                        emptyStructure,
                        100,
                        0L,
                        true,
                        PermissionGameTests::importNeedsEditNode));
    }

    private static void levelsDecideWithoutPermissionsMod(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer player = TestPlayers.join(server);
        try {
            assertPermissions(helper, player.createCommandSourceStack(), false, "a player who isn't an op");
            // What `execute as <player>` from the console or a function gives.
            assertPermissions(
                    helper,
                    player.createCommandSourceStack().withPermission(Commands.LEVEL_GAMEMASTERS),
                    true,
                    "a level 2 source for a player who isn't an op");
            op(server, player, Commands.LEVEL_MODERATORS);
            assertPermissions(helper, player.createCommandSourceStack(), false, "an op at level 1");
            op(server, player, Commands.LEVEL_GAMEMASTERS);
            assertPermissions(helper, player.createCommandSourceStack(), true, "an op at level 2");
        } finally {
            server.getPlayerList().getOps().remove(player.getGameProfile());
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    private static void consoleGetsGamemasterNodes(GameTestHelper helper) {
        assertPermissions(helper, helper.getLevel().getServer().createCommandSourceStack(), true, "the server console");
        helper.succeed();
    }

    private static void reloadNeedsEditNode(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer player = TestPlayers.join(server);
        try {
            helper.assertFalse(
                    canReload(player.createCommandSourceStack()), "a player without customquesting.edit can reload");
            op(server, player, Commands.LEVEL_GAMEMASTERS);
            helper.assertTrue(
                    canReload(player.createCommandSourceStack()), "a player with customquesting.edit can't reload");
        } finally {
            server.getPlayerList().getOps().remove(player.getGameProfile());
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    private static void importNeedsEditNode(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer player = TestPlayers.join(server);
        try {
            helper.assertFalse(
                    canUse(player.createCommandSourceStack(), "import"),
                    "a player without customquesting.edit can import");
            op(server, player, Commands.LEVEL_GAMEMASTERS);
            helper.assertTrue(
                    canUse(player.createCommandSourceStack(), "import"),
                    "a player with customquesting.edit can't import");
        } finally {
            server.getPlayerList().getOps().remove(player.getGameProfile());
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    public static boolean canReload(CommandSourceStack source) {
        return canUse(source, "reload");
    }

    private static boolean canUse(CommandSourceStack source, String command) {
        return source.getServer()
                .getCommands()
                .getDispatcher()
                .findNode(List.of(CustomQuesting.MOD_ID, command))
                .canUse(source);
    }

    private static void op(MinecraftServer server, ServerPlayer player, int level) {
        server.getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), level, false));
    }

    private static void assertPermissions(
            GameTestHelper helper, CommandSourceStack source, boolean granted, String who) {
        helper.assertValueEqual(
                Platform.CURRENT.hasPermission(source, QuestPermission.EDIT), granted, who + "'s edit permission");
        helper.assertValueEqual(
                Platform.CURRENT.hasPermission(source, QuestPermission.ADMIN), granted, who + "'s admin permission");
        helper.assertValueEqual(
                Platform.CURRENT.hasPermission(source, QuestPermission.EDIT_PERSONAL),
                false,
                who + "'s personal edit permission");
    }
}
