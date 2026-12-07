package io.github.tjkdev1.customquesting.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.task.CraftTask;
import io.github.tjkdev1.customquesting.task.CraftTaskTracker;
import io.github.tjkdev1.customquesting.task.CriterionTask;
import io.github.tjkdev1.customquesting.task.CriterionTaskTracker;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

public final class TestTasks {
    private TestTasks() {}

    public static CriterionTask start(ServerPlayer player, String name, Criterion<?> criterion, int count) {
        CriterionTask task = new CriterionTask(id(name), criterion, count);
        CriterionTaskTracker.INSTANCE.start(player.getAdvancements(), player.getUUID(), task);
        return task;
    }

    public static CraftTask start(ServerPlayer player, String name, Item result, int count) {
        CraftTask task =
                new CraftTask(id(name), ItemPredicate.Builder.item().of(result).build(), count);
        CraftTaskTracker.INSTANCE.start(player.getUUID(), task);
        return task;
    }

    // Reads a trigger and its conditions in the form a criterion task's file holds them.
    public static Criterion<?> criterion(ServerPlayer player, String json) {
        return Criterion.CODEC
                .parse(
                        RegistryOps.create(JsonOps.INSTANCE, player.server.registryAccess()),
                        JsonParser.parseString(json))
                .getOrThrow(message -> new GameTestAssertException("Invalid criterion " + json + ": " + message));
    }

    public static void assertProgress(ServerPlayer player, CriterionTask task, int expected) {
        assertProgress(task.id(), CriterionTaskTracker.INSTANCE.progress(player.getUUID(), task.id()), expected);
    }

    public static void assertProgress(ServerPlayer player, CraftTask task, int expected) {
        assertProgress(task.id(), CraftTaskTracker.INSTANCE.progress(player.getUUID(), task.id()), expected);
    }

    private static void assertProgress(ResourceLocation task, int actual, int expected) {
        if (actual != expected) {
            throw new GameTestAssertException("Expected progress " + expected + " on " + task + ", but was " + actual);
        }
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "task/gametest/" + name);
    }
}
