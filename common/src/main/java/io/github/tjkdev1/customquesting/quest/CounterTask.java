package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

// A counter task: its type's own fields, then the fields every counter task has. See docs/FORMAT.md#task-fields.
public record CounterTask<F>(F fields, int count, boolean distinct, boolean automation) {
    public static <F> MapCodec<CounterTask<F>> codec(MapCodec<F> fields) {
        return RecordCodecBuilder.mapCodec(instance -> instance.group(
                        fields.forGetter(CounterTask::fields),
                        Fields.optional("count", Fields.POSITIVE_INT, 1).forGetter(CounterTask::count),
                        Fields.optional("distinct", Codec.BOOL, false).forGetter(CounterTask::distinct),
                        Fields.optional("automation", Codec.BOOL, false).forGetter(CounterTask::automation))
                .apply(instance, CounterTask::new));
    }
}
