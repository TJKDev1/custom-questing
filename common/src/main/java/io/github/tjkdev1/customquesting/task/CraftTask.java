package io.github.tjkdev1.customquesting.task;

import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.resources.ResourceLocation;

public record CraftTask(ResourceLocation id, ItemPredicate result, int count) {}
