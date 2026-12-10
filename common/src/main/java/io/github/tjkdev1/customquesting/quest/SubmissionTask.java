package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

// A submission task: what it takes, how much, whether it takes it or only needs the player to have it, and the ids of
// the stores to count or take from, in order. See docs/FORMAT.md#task-fields.
public record SubmissionTask<F>(F filter, int amount, boolean consume, List<ResourceLocation> from) {
    public static <F> MapCodec<SubmissionTask<F>> codec(
            MapCodec<F> filter, MapCodec<Integer> amount, MapCodec<List<ResourceLocation>> from) {
        return RecordCodecBuilder.mapCodec(instance -> instance.group(
                        filter.forGetter(SubmissionTask::filter),
                        amount.forGetter(SubmissionTask::amount),
                        Fields.optional("consume", Codec.BOOL, false).forGetter(SubmissionTask::consume),
                        from.forGetter(SubmissionTask::from))
                .apply(instance, SubmissionTask::new));
    }
}
