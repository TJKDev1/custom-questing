package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.network.ProtocolCheck;
import io.github.tjkdev1.customquesting.network.ProtocolVersion;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;

public final class FabricPlatform implements Platform {
    private static final String PERMISSIONS_API = "fabric-permissions-api-v0";
    private static final String PERMISSIONS_API_CHECK =
            "io.github.tjkdev1.customquesting.fabric.compat.fabricpermissionsapi.PermissionsApiCheck";

    private final PermissionCheck permissionCheck = loadPermissionCheck();

    @Override
    public String loaderName() {
        return "Fabric";
    }

    @Override
    public Map<String, String> modVersions() {
        return FabricLoader.getInstance().getAllMods().stream()
                .map(ModContainer::getMetadata)
                .collect(Collectors.toUnmodifiableMap(
                        ModMetadata::getId, mod -> mod.getVersion().getFriendlyString()));
    }

    // Version.parse throws only for an empty string.
    @Override
    public int compareVersions(String first, String second) {
        try {
            return Version.parse(first).compareTo(Version.parse(second));
        } catch (VersionParsingException e) {
            throw new IllegalArgumentException("Can't compare versions " + first + " and " + second, e);
        }
    }

    @Override
    public String modVersion() {
        return FabricLoader.getInstance()
                .getModContainer(CustomQuesting.MOD_ID)
                .orElseThrow(() -> new IllegalStateException(CustomQuesting.MOD_ID + " isn't in Fabric's mod list"))
                .getMetadata()
                .getVersion()
                .getFriendlyString();
    }

    // Fabric API's FakePlayer documents an instanceof check as the way to tell.
    @Override
    public boolean isFakePlayer(ServerPlayer player) {
        return player instanceof FakePlayer;
    }

    // Fabric API calls play handlers on the server thread.
    @Override
    public <T extends CustomPacketPayload> void registerServerBound(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler) {
        PayloadTypeRegistry.playC2S().register(type, codec);
        ServerPlayNetworking.registerGlobalReceiver(
                type, (payload, context) -> handler.accept(payload, context.player()));
    }

    @Override
    public <T extends CustomPacketPayload> void registerClientBound(
            CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        PayloadTypeRegistry.playS2C().register(type, codec);
    }

    static void registerProtocolCheck() {
        PayloadTypeRegistry.configurationS2C().register(ProtocolVersion.TYPE, ProtocolVersion.STREAM_CODEC);
        PayloadTypeRegistry.configurationC2S().register(ProtocolVersion.TYPE, ProtocolVersion.STREAM_CODEC);
        // CONFIGURE fires once the client has listed its channels, or has shown by its silence that it has none.
        ServerConfigurationConnectionEvents.CONFIGURE.register((listener, server) -> {
            if (ServerConfigurationNetworking.canSend(listener, ProtocolVersion.TYPE)) {
                listener.addTask(new ProtocolCheck(listener));
            } else {
                listener.disconnect(ProtocolVersion.missingModRefusal(Platform.CURRENT.modVersion()));
            }
        });
        // Fabric API calls configuration handlers on the network thread.
        ServerConfigurationNetworking.registerGlobalReceiver(
                ProtocolVersion.TYPE,
                (client, context) -> context.server().execute(() -> checkProtocol(client, context.networkHandler())));
    }

    private static void checkProtocol(ProtocolVersion client, ServerConfigurationPacketListenerImpl listener) {
        ProtocolCheck.refusal(listener, client)
                .ifPresentOrElse(listener::disconnect, () -> listener.completeTask(ProtocolCheck.TYPE));
    }

    @Override
    public boolean hasPermission(CommandSourceStack source, QuestPermission permission) {
        return permissionCheck.hasPermission(source, permission);
    }

    private static PermissionCheck loadPermissionCheck() {
        if (!FabricLoader.getInstance().isModLoaded(PERMISSIONS_API)) {
            return (source, permission) -> permission.isGrantedByDefault(source);
        }
        try {
            return Class.forName(PERMISSIONS_API_CHECK)
                    .asSubclass(PermissionCheck.class)
                    .getConstructor()
                    .newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Can't load " + PERMISSIONS_API_CHECK, e);
        }
    }
}
