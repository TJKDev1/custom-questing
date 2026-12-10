package io.github.tjkdev1.customquesting.platform;

import java.util.Map;
import java.util.ServiceLoader;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Item;

public interface Platform {
    Platform CURRENT = ServiceLookup.required(
            ServiceLoader.load(Platform.class).findFirst().orElse(null), Platform.class);

    String loaderName();

    // Every loaded mod's id and version.
    Map<String, String> modVersions();

    // Orders two mod versions the way the loader orders them in dependency ranges.
    int compareVersions(String first, String second);

    String modVersion();

    // A fake player is a ServerPlayer that a block or machine acts through, such as a deployer.
    boolean isFakePlayer(ServerPlayer player);

    default boolean hasPermission(CommandSourceStack source, QuestPermission permission) {
        return permission.isGrantedByDefault(source);
    }

    // Runs the task after the SavedData file writes queued so far, on the thread that runs them. Vanilla writes them
    // on the thread that saves, so the task runs now. NeoForge writes them on its IO worker.
    default void runAfterSavedDataWrites(Runnable task) {
        task.run();
    }

    // Call it from CustomQuesting.init. Fabric registers into the vanilla registry there; NeoForge has frozen it by
    // then and waits for its RegisterEvent.
    default void registerItem(ResourceLocation id, Supplier<Item> item) {
        Registry.register(BuiltInRegistries.ITEM, id, item.get());
    }

    // Call it through ServerBoundPayloads, which drops payloads from players who have left. The handler runs on the
    // server thread.
    <T extends CustomPacketPayload> void registerServerBound(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler);

    // The client's handler is set by each loader's client entry point; a dedicated server only sends the payload.
    <T extends CustomPacketPayload> void registerClientBound(
            CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec);

    default void send(ServerPlayer player, CustomPacketPayload payload) {
        player.connection.send(new ClientboundCustomPayloadPacket(payload));
    }

    // Call it from CustomQuesting.init. Fabric registers into the vanilla registry there; NeoForge has frozen it by
    // then and waits for its RegisterEvent.
    default void registerSoundEvent(ResourceLocation id) {
        Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }
}
