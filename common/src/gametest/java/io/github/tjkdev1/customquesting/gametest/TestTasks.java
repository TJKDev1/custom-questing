package io.github.tjkdev1.customquesting.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.task.CriterionTask;
import io.github.tjkdev1.customquesting.task.CriterionTaskTracker;
import net.minecraft.advancements.Criterion;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class TestTasks {
    private TestTasks() {}

    public static CriterionTask start(ServerPlayer player, String name, Criterion<?> criterion, int count) {
        CriterionTask task = new CriterionTask(
                ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "task/gametest/" + name),
                criterion,
                count);
        CriterionTaskTracker.INSTANCE.start(player.getAdvancements(), player.getUUID(), task);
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
        int actual = CriterionTaskTracker.INSTANCE.progress(player.getUUID(), task.id());
        if (actual != expected) {
            throw new GameTestAssertException(
                    "Expected progress " + expected + " on " + task.id() + ", but was " + actual);
        }
    }
}
