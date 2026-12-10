package io.github.tjkdev1.customquesting.gametest;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.progress.TeamProgress;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.task.CraftTask;
import io.github.tjkdev1.customquesting.task.CraftTaskTracker;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

public final class TestTasks {
    private static final String TASK = "task";
    private static final Codec<Quest> QUEST = Quest.codec(CustomQuesting.taskTypes(), new TypeRegistry<>(), false);

    private TestTasks() {}

    // A criterion task in a quest of its own, with its progress in a store of its own, so tests share neither progress
    // nor frontiers. fields holds the trigger and conditions as a quest file writes them.
    public static CriterionTestTask start(ServerPlayer player, String name, String fields, int count) {
        return start(List.of(player), name, fields, count);
    }

    // The first member's UUID is the team's.
    public static CriterionTestTask start(List<ServerPlayer> members, String name, String fields, int count) {
        JsonObject task = JsonParser.parseString(fields).getAsJsonObject();
        task.addProperty("id", TASK);
        task.addProperty("type", "customquesting:criterion");
        task.addProperty("count", count);
        JsonArray tasks = new JsonArray();
        tasks.add(task);
        JsonObject json = new JsonObject();
        json.addProperty("title", name);
        json.add("tasks", tasks);
        ServerPlayer first = members.get(0);
        Quest quest = QUEST.parse(RegistryOps.create(JsonOps.INSTANCE, first.server.registryAccess()), json)
                .getOrThrow(message -> new GameTestAssertException("Invalid task " + fields + ": " + message));
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("gametest", "criterion/" + name);
        QuestIndex index = new QuestIndex(
                TestBooks.books(),
                Map.of(
                        ResourceLocation.fromNamespaceAndPath("gametest", "criterion"),
                        TestBooks.decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Criterion\"}")),
                Map.of(id, quest),
                List.of());
        ProgressStore store = new ProgressStore();
        UUID team = first.getUUID();
        QuestStates states = QuestStates.of(store, index);
        for (ServerPlayer member : members) {
            store.join(member.getUUID(), team);
            states.loggedIn(team, member.getUUID());
        }
        return new CriterionTestTask(states, store, id, count);
    }

    public static CraftTask start(ServerPlayer player, String name, Item result, int count) {
        CraftTask task = new CraftTask(
                ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "task/gametest/" + name),
                ItemPredicate.Builder.item().of(result).build(),
                count);
        CraftTaskTracker.INSTANCE.start(player.getUUID(), task);
        return task;
    }

    public static void assertProgress(ServerPlayer player, CriterionTestTask task, int expected) {
        TeamProgress progress = task.store().team(task.states().team(player.getUUID()));
        // Completing a quest drops its task counts.
        long actual = progress.isComplete(task.quest()) ? task.count() : progress.count(task.quest(), TASK);
        assertProgress(task.quest(), actual, expected);
    }

    public static void assertProgress(ServerPlayer player, CraftTask task, int expected) {
        assertProgress(task.id(), CraftTaskTracker.INSTANCE.progress(player.getUUID(), task.id()), expected);
    }

    private static void assertProgress(ResourceLocation task, long actual, int expected) {
        if (actual != expected) {
            throw new GameTestAssertException("Expected progress " + expected + " on " + task + ", but was " + actual);
        }
    }

    public record CriterionTestTask(QuestStates states, ProgressStore store, ResourceLocation quest, int count) {}
}
