package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.task.TaskShape;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

// A counter type's codec is CounterTask.codec of its own fields.
public record TaskType<T>(
        ResourceLocation id,
        MapCodec<T> codec,
        TaskShape<T> shape,
        boolean experimental,
        List<String> experimentalFields)
        implements EntryType<T> {}
