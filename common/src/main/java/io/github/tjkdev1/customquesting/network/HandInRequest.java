package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// The player hands in a submission task with consume.
public record HandInRequest(ResourceLocation quest, String task) implements CustomPacketPayload {
    public static final Type<HandInRequest> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "hand_in"));
    public static final StreamCodec<FriendlyByteBuf, HandInRequest> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            HandInRequest::quest,
            ByteBufCodecs.STRING_UTF8,
            HandInRequest::task,
            HandInRequest::new);

    @Override
    public Type<HandInRequest> type() {
        return TYPE;
    }
}
