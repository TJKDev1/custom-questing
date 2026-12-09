package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// The player clicks a checkmark task.
public record CheckmarkClick(ResourceLocation quest, String task) implements CustomPacketPayload {
    public static final Type<CheckmarkClick> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "checkmark_click"));
    public static final StreamCodec<FriendlyByteBuf, CheckmarkClick> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            CheckmarkClick::quest,
            ByteBufCodecs.STRING_UTF8,
            CheckmarkClick::task,
            CheckmarkClick::new);

    @Override
    public Type<CheckmarkClick> type() {
        return TYPE;
    }
}
