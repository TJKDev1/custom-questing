package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// Sent by the client when the player opens a chapter, and with no chapter when they close the book.
public record OpenChapter(@Nullable ResourceLocation chapter) implements CustomPacketPayload {
    public static final Type<OpenChapter> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "open_chapter"));

    public static final StreamCodec<FriendlyByteBuf, OpenChapter> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC),
            open -> Optional.ofNullable(open.chapter),
            chapter -> new OpenChapter(chapter.orElse(null)));

    @Override
    public Type<OpenChapter> type() {
        return TYPE;
    }
}
