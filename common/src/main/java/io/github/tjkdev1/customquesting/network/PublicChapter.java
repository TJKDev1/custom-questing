package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// A chapter's visible and locked quests without their notes: a JSON object of quest files by quest id, the same for
// every player. The client caches it on disk under its hash. See docs/DESIGN.md#sync.
public record PublicChapter(ResourceLocation chapter, String quests) implements CustomPacketPayload {
    public static final Type<PublicChapter> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "public_chapter"));

    // A custom payload holds at most 1 MiB, and a character takes up to 3 bytes in UTF-8.
    private static final int MAX_LENGTH = 1024 * 1024 / 3 - 1024;

    public static final StreamCodec<FriendlyByteBuf, PublicChapter> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            PublicChapter::chapter,
            ByteBufCodecs.stringUtf8(MAX_LENGTH),
            PublicChapter::quests,
            PublicChapter::new);

    // The first 8 bytes of the SHA-256 of the text in UTF-8. Cache entries are kept per server, and a server only
    // collides with its own chapters.
    public static long hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(digest).getLong();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime has SHA-256", e);
        }
    }

    @Override
    public Type<PublicChapter> type() {
        return TYPE;
    }
}
