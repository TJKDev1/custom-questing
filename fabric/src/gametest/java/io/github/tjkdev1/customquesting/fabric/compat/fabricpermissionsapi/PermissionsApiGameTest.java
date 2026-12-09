package io.github.tjkdev1.customquesting.fabric.compat.fabricpermissionsapi;

import com.mojang.authlib.GameProfile;
import io.github.tjkdev1.customquesting.gametest.PermissionGameTests;
import io.github.tjkdev1.customquesting.gametest.TestPlayers;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.lucko.fabric.api.permissions.v0.PermissionCheckEvent;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.util.TriState;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;

public final class PermissionsApiGameTest {
    // What the test listener answers, which stands in for a permissions mod. It answers only for the players in this
    // map, so other GameTests get the defaults. GameTests run on the server thread only.
    private static final Map<UUID, TriState> ANSWERS = new HashMap<>();

    // runGameTestWithoutPermissionsApi disables the library, so there's nothing to listen to.
    @GameTestGenerator
    public static List<TestFunction> permissionsApi() {
        if (!FabricLoader.getInstance().isModLoaded("fabric-permissions-api-v0")) {
            return List.of();
        }
        PermissionCheckEvent.EVENT.register(PermissionsApiGameTest::answer);
        return List.of(new TestFunction(
                "customquesting",
                "permissionsapi.permissionsmodanswerdecides",
                FabricGameTest.EMPTY_STRUCTURE,
                100,
                0L,
                true,
                PermissionsApiGameTest::permissionsModAnswerDecides));
    }

    private static TriState answer(SharedSuggestionProvider source, String permission) {
        ServerPlayer player = source instanceof CommandSourceStack stack ? stack.getPlayer() : null;
        return player == null ? TriState.DEFAULT : ANSWERS.getOrDefault(player.getUUID(), TriState.DEFAULT);
    }

    private static void permissionsModAnswerDecides(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        ServerPlayer granted = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "granted"));
        ServerPlayer denied = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "denied"));
        ANSWERS.put(granted.getUUID(), TriState.TRUE);
        ANSWERS.put(denied.getUUID(), TriState.FALSE);
        server.getPlayerList()
                .getOps()
                .add(new ServerOpListEntry(denied.getGameProfile(), Commands.LEVEL_GAMEMASTERS, false));
        try {
            for (QuestPermission permission : QuestPermission.values()) {
                assertPermission(helper, granted.createCommandSourceStack(), permission, true, "a player it grants");
                assertPermission(helper, denied.createCommandSourceStack(), permission, false, "an op it denies");
            }
            helper.assertTrue(
                    PermissionGameTests.canReload(granted.createCommandSourceStack()),
                    "a player it grants customquesting.edit can't reload");
            helper.assertFalse(
                    PermissionGameTests.canReload(denied.createCommandSourceStack()),
                    "an op it denies customquesting.edit can reload");
        } finally {
            server.getPlayerList().getOps().remove(denied.getGameProfile());
            ANSWERS.remove(granted.getUUID());
            ANSWERS.remove(denied.getUUID());
            TestPlayers.leave(granted);
            TestPlayers.leave(denied);
        }
        helper.succeed();
    }

    private static void assertPermission(
            GameTestHelper helper,
            CommandSourceStack source,
            QuestPermission permission,
            boolean expected,
            String who) {
        helper.assertValueEqual(
                Platform.CURRENT.hasPermission(source, permission), expected, permission.node() + " for " + who);
    }
}
