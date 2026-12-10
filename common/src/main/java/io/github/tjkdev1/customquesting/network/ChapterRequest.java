package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// Sent by the client for a chapter whose public part it hasn't cached.
public record ChapterRequest(ResourceLocation chapter) implements CustomPacketPayload {
    public static final Type<ChapterRequest> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "chapter_request"));

    public static final StreamCodec<FriendlyByteBuf, ChapterRequest> STREAM_CODEC =
            StreamCodec.composite(ResourceLocation.STREAM_CODEC, ChapterRequest::chapter, ChapterRequest::new);

    @Override
    public Type<ChapterRequest> type() {
        return TYPE;
    }
}
