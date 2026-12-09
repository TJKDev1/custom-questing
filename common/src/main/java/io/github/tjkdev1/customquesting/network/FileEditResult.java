package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ByIdMap;

// The server's answer to a FileEdit. current is the file on disk for a STALE edit, or empty if it has no file, and
// empty for every other outcome.
public record FileEditResult(ResourceLocation file, Outcome outcome, Component message, String current)
        implements CustomPacketPayload {
    public static final Type<FileEditResult> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "file_edit_result"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FileEditResult> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            FileEditResult::file,
            ByteBufCodecs.idMapper(
                    ByIdMap.continuous(Outcome::ordinal, Outcome.values(), ByIdMap.OutOfBoundsStrategy.ZERO),
                    Outcome::ordinal),
            FileEditResult::outcome,
            ComponentSerialization.STREAM_CODEC,
            FileEditResult::message,
            ByteBufCodecs.stringUtf8(FileEdit.MAX_BYTES),
            FileEditResult::current,
            FileEditResult::new);

    @Override
    public Type<FileEditResult> type() {
        return TYPE;
    }

    public enum Outcome {
        ACCEPTED,
        NO_PERMISSION,
        RATE_LIMITED,
        TOO_LARGE,
        NOT_A_QUEST_FILE,
        STALE,
        INVALID,
        WRITE_FAILED
    }
}
