package io.github.tjkdev1.customquesting.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class ClaimRequestTest {
    private static final ResourceLocation QUEST = ResourceLocation.fromNamespaceAndPath("examplepack", "start");

    @Test
    void picksSurviveARoundTrip() {
        ClaimRequest request = new ClaimRequest(QUEST, Map.of("pick", List.of(2, 0), "other", List.of(1)));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        ClaimRequest.STREAM_CODEC.encode(buffer, request);

        assertEquals(request, ClaimRequest.STREAM_CODEC.decode(buffer));
    }

    // 32767 one-byte indices, the most a list may hold, plus the quest id and the map make more than 32767 bytes.
    @Test
    void requestOverTheByteLimitIsRefused() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        ClaimRequest.STREAM_CODEC.encode(
                buffer, new ClaimRequest(QUEST, Map.of("pick", Collections.nCopies(ClaimRequest.MAX_BYTES, 1))));

        assertThrows(IllegalArgumentException.class, () -> ClaimRequest.STREAM_CODEC.decode(buffer));
    }
}
