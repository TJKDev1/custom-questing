package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// The player claims the quest's rewards. picks holds the indices the player picked in each choice reward, by the
// reward's id.
public record ClaimRequest(ResourceLocation quest, Map<String, List<Integer>> picks) implements CustomPacketPayload {
    public static final Type<ClaimRequest> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "claim_request"));

    // Vanilla limits only unknown payloads to 32767 bytes; a registered one may fill the 8 MiB packet. This one is
    // refused above 32767 bytes, which bounds the map, its ids and its lists before they're read.
    static final int MAX_BYTES = 32767;

    private static final StreamCodec<FriendlyByteBuf, ClaimRequest> FIELDS = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            ClaimRequest::quest,
            ByteBufCodecs.map(
                    HashMap::new,
                    ByteBufCodecs.stringUtf8(MAX_BYTES),
                    ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX_BYTES)),
                    MAX_BYTES),
            ClaimRequest::picks,
            ClaimRequest::new);

    public static final StreamCodec<FriendlyByteBuf, ClaimRequest> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ClaimRequest decode(FriendlyByteBuf buffer) {
            if (buffer.readableBytes() > MAX_BYTES) {
                throw new IllegalArgumentException(
                        "Claim request has " + buffer.readableBytes() + " bytes, more than " + MAX_BYTES);
            }
            return FIELDS.decode(buffer);
        }

        @Override
        public void encode(FriendlyByteBuf buffer, ClaimRequest request) {
            FIELDS.encode(buffer, request);
        }
    };

    @Override
    public Type<ClaimRequest> type() {
        return TYPE;
    }
}
