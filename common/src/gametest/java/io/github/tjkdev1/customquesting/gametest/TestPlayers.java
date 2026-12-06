package io.github.tjkdev1.customquesting.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

// Players that join through PlayerList the way a real client does, so each owns a PlayerAdvancements. Vanilla's
// GameTestHelper.makeMockServerPlayerInLevel does the same, but it's deprecated for removal and always creates a new
// profile, which rules out leaving and rejoining.
public final class TestPlayers {
    // What the server sent each online test player, in place of a client. GameTests run on the server thread only.
    private static final Map<UUID, EmbeddedChannel> CHANNELS = new HashMap<>();

    private TestPlayers() {}

    public static ServerPlayer join(MinecraftServer server) {
        return join(server, new GameProfile(UUID.randomUUID(), "test-player"));
    }

    public static ServerPlayer join(MinecraftServer server, GameProfile profile) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        // As in vanilla's mock player, the connection gets an in-memory channel instead of a socket.
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        CHANNELS.put(profile.getId(), channel);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        // The server ignores block and entity clicks until the client confirms the teleport sent on join.
        for (Object message : received(player)) {
            if (message instanceof ClientboundPlayerPositionPacket position) {
                player.connection.handleAcceptTeleportPacket(
                        new ServerboundAcceptTeleportationPacket(position.getId()));
            }
        }
        return player;
    }

    // Returns the packets sent to the player since the last call.
    public static List<Object> received(ServerPlayer player) {
        EmbeddedChannel channel = CHANNELS.get(player.getUUID());
        if (channel == null) {
            throw new IllegalStateException("Player " + player.getUUID() + " didn't join through TestPlayers");
        }
        List<Object> messages = new ArrayList<>();
        for (Object message = channel.readOutbound(); message != null; message = channel.readOutbound()) {
            messages.add(message);
        }
        return messages;
    }

    public static void leave(ServerPlayer player) {
        player.server.getPlayerList().remove(player);
        CHANNELS.remove(player.getUUID());
    }
}
