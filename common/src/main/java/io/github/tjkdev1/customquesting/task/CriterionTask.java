package io.github.tjkdev1.customquesting.task;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JavaOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.CounterTask;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.TaskType;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.CriterionTriggerInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import org.jspecify.annotations.Nullable;

// A counter task on any registered advancement trigger, which matches the conditions itself. See
// docs/COMPAT.md#criterion-tasks.
public final class CriterionTask {
    private static final MapCodec<CriterionTrigger<?>> TRIGGER = Fields.required("trigger", CriteriaTriggers.CODEC);
    private static final String CONDITIONS = "conditions";
    // Criterion.CODEC reads the same two fields, but its errors don't name the field that failed.
    static final MapCodec<Conditions> CONDITIONS_CODEC = new MapCodec<>() {
        @Override
        public <T> Stream<T> keys(DynamicOps<T> ops) {
            return Stream.of(ops.createString("trigger"), ops.createString(CONDITIONS));
        }

        @Override
        public <T> DataResult<Conditions> decode(DynamicOps<T> ops, MapLike<T> input) {
            T written = input.get(CONDITIONS);
            return TRIGGER.decode(ops, input)
                    .flatMap(trigger -> criterion(trigger, ops, written == null ? ops.emptyMap() : written))
                    .map(criterion -> new Conditions(
                            criterion, written == null ? null : ops.convertTo(JavaOps.INSTANCE, written)));
        }

        @Override
        public <T> RecordBuilder<T> encode(Conditions input, DynamicOps<T> ops, RecordBuilder<T> prefix) {
            TRIGGER.encode(input.criterion().trigger(), ops, prefix);
            if (input.written() != null) {
                prefix.add(CONDITIONS, JavaOps.INSTANCE.convertTo(ops, input.written()));
            }
            return prefix;
        }
    };
    public static final TaskType<CounterTask<Conditions>> TYPE = new TaskType<>(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "criterion"),
            CounterTask.codec(CONDITIONS_CODEC).validate(CriterionTask::rejectDistinct),
            new TaskShape.Counter<Conditions, Unit>(CriterionTaskTracker.INSTANCE, (conditions, event) -> true),
            false,
            List.of());

    // written is the conditions as the file wrote them, in JavaOps, or null if it left them out. Tasks are encoded
    // from it, which needs no registries: ProgressStore fingerprints tasks without any, and encoding the criterion
    // needs the registries it was decoded with.
    public record Conditions(
            Criterion<?> criterion, @Nullable Object written) {}

    private CriterionTask() {}

    private static <T, C extends CriterionTriggerInstance> DataResult<Criterion<?>> criterion(
            CriterionTrigger<C> trigger, DynamicOps<T> ops, T conditions) {
        return trigger.codec()
                .parse(ops, conditions)
                .<Criterion<?>>map(instance -> new Criterion<>(trigger, instance))
                .mapError(error -> CONDITIONS + ": " + error);
    }

    // A trigger says only that something happened, never which thing, so there is nothing to count as different.
    private static DataResult<CounterTask<Conditions>> rejectDistinct(CounterTask<Conditions> task) {
        return task.distinct()
                ? DataResult.error(() -> "distinct: A criterion task can't count distinct things")
                : DataResult.success(task);
    }
}
