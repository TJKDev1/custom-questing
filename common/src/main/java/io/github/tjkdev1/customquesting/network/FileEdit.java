package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// Asks the server to replace a book, chapter or quest file in the pack folder. file is a file id such as
// examplepack:customquesting/quest/main/start.json. baseHash is the SHA-256 of the file the edit started from, in
// lowercase hex, or empty for a new file. See docs/EDITORS.md#concurrent-edits.
public record FileEdit(ResourceLocation file, String baseHash, String content) implements CustomPacketPayload {
    // The largest file an edit writes, in UTF-8 bytes of canonical form. The canonical fixture's largest file is 2 KiB.
    public static final int MAX_BYTES = 65_536;

    public static final Type<FileEdit> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "file_edit"));

    // Bounds what the server decodes. PackEditor checks the size of the canonical form it writes.
    public static final StreamCodec<RegistryFriendlyByteBuf, FileEdit> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            FileEdit::file,
            ByteBufCodecs.stringUtf8(64),
            FileEdit::baseHash,
            ByteBufCodecs.stringUtf8(MAX_BYTES),
            FileEdit::content,
            FileEdit::new);

    @Override
    public Type<FileEdit> type() {
        return TYPE;
    }
}
