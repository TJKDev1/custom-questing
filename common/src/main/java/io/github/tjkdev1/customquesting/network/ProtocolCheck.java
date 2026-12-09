package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener;
import net.minecraft.server.network.ConfigurationTask;

// Holds the client in the configuration phase until it answers with its own ProtocolVersion. When the answer arrives,
// each loader disconnects the client with the refusal, or finishes the task if there is none.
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

    // An answer the server didn't ask for, or a second one, is refused before the protocols are compared; finishing the
    // task then would throw, because it isn't the current one.
    public static Optional<Component> refusal(ServerConfigurationPacketListener listener, ProtocolVersion client) {
        if (!WAITING.remove(listener)) {
            return Optional.of(ProtocolVersion.unaskedRefusal());
        }
        return client.refusal(ProtocolVersion.current());
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
