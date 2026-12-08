package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.MapCodec;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

public sealed interface EntryType<T> permits TaskType, RewardType {
    ResourceLocation id();

    // Reads the type's own fields; the registry reads id and type.
    MapCodec<T> codec();

    boolean experimental();

    List<String> experimentalFields();
}
