package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.util.function.Consumer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.network.ConfigurationTask;

// Holds the client in the configuration phase until it answers with its own ProtocolVersion. Each loader finishes the
// task or disconnects the client when the answer arrives.
public final class ProtocolCheck implements ConfigurationTask {
    public static final Type TYPE = new Type(CustomQuesting.MOD_ID + ":protocol_check");

    @Override
    public void start(Consumer<Packet<?>> send) {
        send.accept(new ClientboundCustomPayloadPacket(ProtocolVersion.current()));
    }

    @Override
    public Type type() {
        return TYPE;
    }
}
