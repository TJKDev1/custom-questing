package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// The player's team completed a quest. The title travels with it because the client may not have the quest's chapter.
// rewardsReady is true when the player claims any of the quest's rewards by hand. theme is the book's theme, or null
// for the
// default theme. See docs/DESIGN.md#sounds-and-toasts.
public record QuestCompleted(
        ResourceLocation quest,
        Component title,
        boolean rewardsReady,
        @Nullable ResourceLocation theme) implements CustomPacketPayload {
    public static final Type<QuestCompleted> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "quest_completed"));
    public static final StreamCodec<RegistryFriendlyByteBuf, QuestCompleted> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC,
            QuestCompleted::quest,
            ComponentSerialization.STREAM_CODEC,
            QuestCompleted::title,
            ByteBufCodecs.BOOL,
            QuestCompleted::rewardsReady,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC),
            completed -> Optional.ofNullable(completed.theme),
            (quest, title, rewardsReady, theme) -> new QuestCompleted(quest, title, rewardsReady, theme.orElse(null)));

    @Override
    public Type<QuestCompleted> type() {
        return TYPE;
    }
}
