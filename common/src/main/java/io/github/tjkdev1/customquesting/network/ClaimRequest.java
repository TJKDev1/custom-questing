package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// The player claims the quest's rewards.
public record ClaimRequest(ResourceLocation quest) implements CustomPacketPayload {
    public static final Type<ClaimRequest> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "claim_request"));
    public static final StreamCodec<FriendlyByteBuf, ClaimRequest> STREAM_CODEC =
            StreamCodec.composite(ResourceLocation.STREAM_CODEC, ClaimRequest::quest, ClaimRequest::new);

    @Override
    public Type<ClaimRequest> type() {
        return TYPE;
    }
}
