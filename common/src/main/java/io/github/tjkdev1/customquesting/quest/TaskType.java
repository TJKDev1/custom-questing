package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public record TaskType<T>(ResourceLocation id, MapCodec<T> codec, boolean experimental, List<String> experimentalFields)
        implements EntryType<T> {}
