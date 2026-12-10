package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// The player's progress in the chapter they have open, and changes to their team's frontier: the quests that are
// available and incomplete, in every chapter. With a chapter, the update starts that chapter's progress over, and with
// frontierReplaced, the frontier. Each entry in quests replaces what the client had for that quest; a quest without an
// entry has no progress. See docs/DESIGN.md#sync.
public record ProgressUpdate(
        @Nullable ResourceLocation chapter,
        boolean frontierReplaced,
        List<QuestProgress> quests,
        List<ResourceLocation> frontierAdded,
        List<ResourceLocation> frontierRemoved)
        implements CustomPacketPayload {
    public static final Type<ProgressUpdate> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "progress_update"));

    // The longest task or reward id ByteBufCodecs.STRING_UTF8 writes.
    public static final int MAX_ID_LENGTH = 32767;

    public static final StreamCodec<FriendlyByteBuf, ProgressUpdate> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC),
            update -> Optional.ofNullable(update.chapter),
            ByteBufCodecs.BOOL,
            ProgressUpdate::frontierReplaced,
            QuestProgress.STREAM_CODEC.apply(ByteBufCodecs.list()),
            ProgressUpdate::quests,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()),
            ProgressUpdate::frontierAdded,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()),
            ProgressUpdate::frontierRemoved,
            (chapter, frontierReplaced, quests, added, removed) ->
                    new ProgressUpdate(chapter.orElse(null), frontierReplaced, quests, added, removed));

    @Override
    public Type<ProgressUpdate> type() {
        return TYPE;
    }

    // tasks holds the tasks with a count above 0. claimed holds the ids of the rewards the player has claimed.
    public record QuestProgress(ResourceLocation quest, boolean complete, List<TaskCount> tasks, List<String> claimed) {
        static final StreamCodec<FriendlyByteBuf, QuestProgress> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC,
                QuestProgress::quest,
                ByteBufCodecs.BOOL,
                QuestProgress::complete,
                TaskCount.STREAM_CODEC.apply(ByteBufCodecs.list()),
                QuestProgress::tasks,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()),
                QuestProgress::claimed,
                QuestProgress::new);
    }

    public record TaskCount(String task, long count) {
        static final StreamCodec<FriendlyByteBuf, TaskCount> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, TaskCount::task, ByteBufCodecs.VAR_LONG, TaskCount::count, TaskCount::new);
    }
}
