package io.github.tjkdev1.customquesting.task;

import net.minecraft.advancements.Criterion;
import net.minecraft.resources.ResourceLocation;

// The id is also the id of the task's listener, so it has the form customquesting:task/<quest>/<task id>.
public record CriterionTask(ResourceLocation id, Criterion<?> criterion, int count) {}
