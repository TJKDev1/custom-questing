package io.github.tjkdev1.customquesting.neoforge;

import com.google.common.collect.Maps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.handler.DefaultPermissionHandler;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;
import net.neoforged.neoforgespi.language.IModInfo;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class NeoForgePlatform implements Platform {
    private static final Logger LOGGER = LoggerFactory.getLogger(NeoForgePlatform.class);
    private static final Map<QuestPermission, PermissionNode<Boolean>> NODES = Arrays.stream(QuestPermission.values())
            .collect(Maps.toImmutableEnumMap(permission -> permission, NeoForgePlatform::createNode));

    @Override
    public String loaderName() {
        return "NeoForge";
    }

    @Override
    public Map<String, String> modVersions() {
        return ModList.get().getMods().stream()
                .collect(Collectors.toUnmodifiableMap(
                        IModInfo::getModId, mod -> mod.getVersion().toString()));
    }

    @Override
    public int compareVersions(String first, String second) {
        return new DefaultArtifactVersion(first).compareTo(new DefaultArtifactVersion(second));
    }

    // NeoForge's permission API answers only for players, and its default handler judges a player by their own level.
    // Without a permissions mod, the source's level decides instead, as on Fabric, so a command run through
    // `execute as <player>` keeps the level it runs at.
    @Override
    public boolean hasPermission(CommandSourceStack source, QuestPermission permission) {
        ServerPlayer player = source.getPlayer();
        if (player == null || DefaultPermissionHandler.IDENTIFIER.equals(PermissionAPI.getActivePermissionHandler())) {
            return permission.isGrantedByDefault(source);
        }
        return PermissionAPI.getPermission(player, node(permission));
    }

    static PermissionNode<Boolean> node(QuestPermission permission) {
        PermissionNode<Boolean> node = NODES.get(permission);
        if (node == null) {
            throw new IllegalStateException("No NeoForge permission node for " + permission);
        }
        return node;
    }

    static void registerNodes(PermissionGatherEvent.Nodes event) {
        NODES.values().forEach(event::addNodes);
    }

    // NeoForge passes null for an offline player. Nothing checks offline players, so they're refused.
    private static PermissionNode<Boolean> createNode(QuestPermission permission) {
        return new PermissionNode<>(
                CustomQuesting.MOD_ID,
                permission.path(),
                PermissionTypes.BOOLEAN,
                (player, id, context) ->
                        player != null && permission.isGrantedByDefault(player.createCommandSourceStack()));
    }

    // IOUtilities chains its tasks with thenRunAsync, so a task that throws would skip every SavedData write after it.
    @Override
    public void runAfterSavedDataWrites(Runnable task) {
        IOUtilities.withIOWorker(() -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                LOGGER.error("A task queued after the SavedData writes failed", e);
            }
        });
    }
}
