package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.TestPlayers;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import net.minecraft.commands.Commands;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.handler.DefaultPermissionHandler;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;

// What other mods get when they ask NeoForge's permission API about our nodes.
@GameTestHolder(CustomQuesting.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PermissionNodeGameTest {
    private PermissionNodeGameTest() {}

    @GameTest(template = "empty")
    public static void nodesAreRegisteredWithLevelDefaults(GameTestHelper helper) {
        helper.assertValueEqual(
                PermissionAPI.getActivePermissionHandler(),
                DefaultPermissionHandler.IDENTIFIER,
                "the active permission handler");
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer player = TestPlayers.join(server);
        try {
            for (QuestPermission permission : QuestPermission.values()) {
                PermissionNode<Boolean> node = NeoForgePlatform.node(permission);
                helper.assertValueEqual(node.getNodeName(), permission.node(), "the NeoForge node's name");
                helper.assertTrue(
                        PermissionAPI.getRegisteredNodes().contains(node),
                        "Expected " + permission.node() + " to be registered");
                helper.assertValueEqual(
                        PermissionAPI.getPermission(player, node),
                        false,
                        permission.node() + " for a player who isn't an op");
            }
            server.getPlayerList()
                    .getOps()
                    .add(new ServerOpListEntry(player.getGameProfile(), Commands.LEVEL_GAMEMASTERS, false));
            for (QuestPermission permission : QuestPermission.values()) {
                helper.assertValueEqual(
                        PermissionAPI.getPermission(player, NeoForgePlatform.node(permission)),
                        permission != QuestPermission.EDIT_PERSONAL,
                        permission.node() + " for an op at level 2");
            }
        } finally {
            server.getPlayerList().getOps().remove(player.getGameProfile());
            TestPlayers.leave(player);
        }
        helper.succeed();
    }
}
