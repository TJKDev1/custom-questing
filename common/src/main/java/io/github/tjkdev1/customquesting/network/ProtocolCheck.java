package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener;
import net.minecraft.server.network.ConfigurationTask;

// Holds the client in the configuration phase until it answers with its own ProtocolVersion. Each loader finishes the
// task or disconnects the client when the answer arrives.
public final class ProtocolCheck implements ConfigurationTask {
    public static final Type TYPE = new Type(CustomQuesting.MOD_ID + ":protocol_check");

    // Weak, so a client that leaves without answering isn't kept. The task starts on the network thread and the answer
    // is read on the server thread.
    private static final Set<ServerConfigurationPacketListener> WAITING =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private final ServerConfigurationPacketListener listener;

    public ProtocolCheck(ServerConfigurationPacketListener listener) {
        this.listener = listener;
    }

    @Override
    public void start(Consumer<Packet<?>> send) {
        WAITING.add(listener);
        send.accept(new ClientboundCustomPayloadPacket(ProtocolVersion.current()));
    }

    // True once per started check. An answer the server didn't ask for, or a second one, gets false; finishing the
    // task then would throw, because it isn't the current one.
    public static boolean takeAnswer(ServerConfigurationPacketListener listener) {
        return WAITING.remove(listener);
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
