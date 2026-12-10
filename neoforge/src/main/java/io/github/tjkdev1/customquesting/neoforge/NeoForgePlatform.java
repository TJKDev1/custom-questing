package io.github.tjkdev1.customquesting.neoforge;

import com.google.common.collect.Maps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.network.ProtocolCheck;
import io.github.tjkdev1.customquesting.network.ProtocolVersion;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.platform.QuestPermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Item;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.DirectionalPayloadHandler;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.RegisterEvent;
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

    // NeoForge takes payloads only during RegisterPayloadHandlersEvent, which fires after every mod's constructor.
    private static final List<Consumer<PayloadRegistrar>> PAYLOADS = new ArrayList<>();
    private static boolean payloadsRegistered;
    // NeoForge freezes the vanilla registries before mod constructors run and opens each in its RegisterEvent.
    private static final Map<ResourceLocation, Supplier<Item>> ITEMS = new LinkedHashMap<>();
    // Set by CustomQuestingNeoForgeClient. NeoForge takes a client-bound payload's handler on both sides, but a
    // dedicated server never receives one.
    private static Consumer<CustomPacketPayload> clientHandler = payload -> {
        throw new IllegalStateException(
                "No client handler for payload " + payload.type().id());
    };
    // NeoForge freezes the vanilla registries before mod constructors run and opens each in its RegisterEvent.
    private static final Set<ResourceLocation> SOUND_EVENTS = new LinkedHashSet<>();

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

    @Override
    public String modVersion() {
        return ModList.get()
                .getModContainerById(CustomQuesting.MOD_ID)
                .orElseThrow(() -> new IllegalStateException(CustomQuesting.MOD_ID + " isn't in NeoForge's mod list"))
                .getModInfo()
                .getVersion()
                .toString();
    }

    // IPlayerExtension.isFakePlayer, which FakePlayer overrides to return true.
    @Override
    public boolean isFakePlayer(ServerPlayer player) {
        return player.isFakePlayer();
    }

    @Override
    public <T extends CustomPacketPayload> void registerServerBound(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler) {
        if (payloadsRegistered) {
            throw new IllegalStateException("Payload " + type.id() + " registered after RegisterPayloadHandlersEvent");
        }
        PAYLOADS.add(registrar -> registrar.playToServer(type, codec, (payload, context) -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                throw new IllegalStateException("Server-bound payload " + type.id() + " has no server player");
            }
            handler.accept(payload, player);
        }));
    }

    @Override
    public <T extends CustomPacketPayload> void registerClientBound(
            CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        if (payloadsRegistered) {
            throw new IllegalStateException("Payload " + type.id() + " registered after RegisterPayloadHandlersEvent");
        }
        PAYLOADS.add(
                registrar -> registrar.playToClient(type, codec, (payload, context) -> clientHandler.accept(payload)));
    }

    @Override
    public void registerItem(ResourceLocation id, Supplier<Item> item) {
        ITEMS.put(id, item);
    }

    static void registerItems(RegisterEvent event) {
        event.register(Registries.ITEM, registry -> ITEMS.forEach((id, item) -> registry.register(id, item.get())));
    }

    public static void setClientHandler(Consumer<CustomPacketPayload> handler) {
        clientHandler = handler;
    }

    // NeoForge throws on a payload whose channel the client didn't open. Every client that passed ProtocolCheck has
    // opened ours; a GameTest's player hasn't.
    @Override
    public void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection.hasChannel(payload)) {
            player.connection.send(new ClientboundCustomPayloadPacket(payload));
        }
    }

    @Override
    public void registerSoundEvent(ResourceLocation id) {
        SOUND_EVENTS.add(id);
    }

    static void registerSoundEvents(RegisterEvent event) {
        event.register(
                Registries.SOUND_EVENT,
                registry -> SOUND_EVENTS.forEach(id -> registry.register(id, SoundEvent.createVariableRangeEvent(id))));
    }

    // Every payload is optional and NeoForge's version of each stays at 1, so NeoForge's own negotiation lets a client
    // without the mod, or with another protocol, through to ProtocolCheck. Its refusal names both mod versions;
    // NeoForge's names neither. The registrar runs handlers on the server thread.
    static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.configurationBidirectional(
                ProtocolVersion.TYPE,
                ProtocolVersion.STREAM_CODEC,
                new DirectionalPayloadHandler<>(
                        (server, context) -> context.reply(ProtocolVersion.current()),
                        NeoForgePlatform::checkProtocol));
        PAYLOADS.forEach(payload -> payload.accept(registrar));
        payloadsRegistered = true;
    }

    static void registerConfigurationTasks(RegisterConfigurationTasksEvent event) {
        ServerConfigurationPacketListener listener = event.getListener();
        if (listener.hasChannel(ProtocolVersion.TYPE)) {
            event.register(new ProtocolCheck(listener));
        } else {
            listener.disconnect(ProtocolVersion.missingModRefusal(Platform.CURRENT.modVersion()));
        }
    }

    private static void checkProtocol(ProtocolVersion client, IPayloadContext context) {
        if (!(context.listener() instanceof ServerConfigurationPacketListener listener)) {
            throw new IllegalStateException(
                    "Server-bound payload " + ProtocolVersion.TYPE.id() + " has no server configuration listener");
        }
        ProtocolCheck.refusal(listener, client)
                .ifPresentOrElse(context::disconnect, () -> context.finishCurrentTask(ProtocolCheck.TYPE));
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
