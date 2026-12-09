package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// The player's team completed a quest. The title travels with it because the client may not have the quest's chapter.
// rewardsReady is true when the player claims the quest's rewards by hand. See docs/DESIGN.md#sounds-and-toasts.
public record QuestCompleted(ResourceLocation quest, Component title, boolean rewardsReady)
        implements CustomPacketPayload {
    public static final Type<QuestCompleted> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "quest_completed"));
    public static final StreamCodec<RegistryFriendlyByteBuf, QuestCompleted> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            QuestCompleted::quest,
            ComponentSerialization.STREAM_CODEC,
            QuestCompleted::title,
            ByteBufCodecs.BOOL,
            QuestCompleted::rewardsReady,
            QuestCompleted::new);

    @Override
    public Type<QuestCompleted> type() {
        return TYPE;
    }
}
