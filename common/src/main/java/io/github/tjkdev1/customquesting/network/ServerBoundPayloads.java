package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.platform.Platform;
import java.util.function.BiConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

public final class ServerBoundPayloads {
    private ServerBoundPayloads() {}

    // The handler runs on the server thread, and never for a player who has left. It still has to check that the
    // player may do what the payload asks.
    public static <T extends CustomPacketPayload> void register(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler) {
        Platform.CURRENT.registerServerBound(type, codec, onlyFromJoined(handler));
    }

    public static <T> BiConsumer<T, ServerPlayer> onlyFromJoined(BiConsumer<T, ServerPlayer> handler) {
        return (payload, player) -> {
            if (isJoined(player)) {
                handler.accept(payload, player);
            }
        };
    }

    // A payload can wait in the server thread's queue after its sender has left.
    private static boolean isJoined(ServerPlayer player) {
        return !player.hasDisconnected()
                && player.equals(player.server.getPlayerList().getPlayer(player.getUUID()));
    }
}
