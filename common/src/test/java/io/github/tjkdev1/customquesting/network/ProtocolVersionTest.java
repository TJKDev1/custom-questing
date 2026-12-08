package io.github.tjkdev1.customquesting.network;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.codec.ByteBufCodecs;
import org.junit.jupiter.api.Test;

class ProtocolVersionTest {
    private static final ProtocolVersion SERVER =
            new ProtocolVersion(ProtocolVersion.PROTOCOL, "1.2.0+1.21.1-neoforge");

    @Test
    void clientWithSameProtocolJoinsWhateverItsModVersion() {
        assertTrue(new ProtocolVersion(ProtocolVersion.PROTOCOL, "1.1.0+1.21.1-fabric")
                .refusal(SERVER)
                .isEmpty());
    }

    @Test
    void clientWithOtherProtocolIsRefusedWithServerThenClientModVersion() {
        Component refusal = new ProtocolVersion(ProtocolVersion.PROTOCOL + 1, "2.0.0+1.21.1-neoforge")
                .refusal(SERVER)
                .orElseThrow();

        TranslatableContents contents = assertInstanceOf(TranslatableContents.class, refusal.getContents());
        assertEquals("customquesting.error.protocol_mismatch", contents.getKey());
        assertArrayEquals(new Object[] {"1.2.0+1.21.1-neoforge", "2.0.0+1.21.1-neoforge"}, contents.getArgs());
    }

    @Test
    void missingModRefusalNamesTheServerModVersion() {
        TranslatableContents contents = assertInstanceOf(
                TranslatableContents.class,
                ProtocolVersion.missingModRefusal("1.2.0+1.21.1-fabric").getContents());

        assertEquals("customquesting.error.mod_missing", contents.getKey());
        assertArrayEquals(new Object[] {"1.2.0+1.21.1-fabric"}, contents.getArgs());
    }

    @Test
    void codecRoundTrips() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        ProtocolVersion.STREAM_CODEC.encode(buffer, SERVER);

        assertEquals(SERVER, ProtocolVersion.STREAM_CODEC.decode(buffer));
    }

    @Test
    void codecRejectsAModVersionOver256Characters() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        ByteBufCodecs.VAR_INT.encode(buffer, ProtocolVersion.PROTOCOL);
        ByteBufCodecs.STRING_UTF8.encode(buffer, "1".repeat(257));

        assertThrows(DecoderException.class, () -> ProtocolVersion.STREAM_CODEC.decode(buffer));
    }

    @Test
    void codecRejectsAModVersionWithALineBreak() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        ByteBufCodecs.VAR_INT.encode(buffer, ProtocolVersion.PROTOCOL);
        ByteBufCodecs.STRING_UTF8.encode(buffer, "1.0.0\n[Server thread/INFO]: forged");

        assertThrows(IllegalArgumentException.class, () -> ProtocolVersion.STREAM_CODEC.decode(buffer));
    }
}
