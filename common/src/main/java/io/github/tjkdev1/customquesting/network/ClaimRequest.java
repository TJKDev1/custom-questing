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
// reward's id. The packet size limit bounds the map and lists.
public record ClaimRequest(ResourceLocation quest, Map<String, List<Integer>> picks) implements CustomPacketPayload {
    public static final Type<ClaimRequest> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "claim_request"));
    public static final StreamCodec<FriendlyByteBuf, ClaimRequest> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            ClaimRequest::quest,
            ByteBufCodecs.map(
                    HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list())),
            ClaimRequest::picks,
            ClaimRequest::new);

    @Override
    public Type<ClaimRequest> type() {
        return TYPE;
    }
}
