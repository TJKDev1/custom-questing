package io.github.tjkdev1.customquesting.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.quest.CounterTask;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.critereon.ConsumeItemTrigger;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

class CriterionTaskTest {
    // Before OPS, which reads the item registry.
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // Item predicates read item lists through the registry lookup in the ops, as the loader's ops do.
    private static final DynamicOps<JsonElement> OPS = RegistryOps.create(
            JsonOps.INSTANCE, HolderLookup.Provider.create(Stream.of(BuiltInRegistries.ITEM.asLookup())));

    private static Codec<Quest> codec() {
        TypeRegistry<TaskType<?>> types = new TypeRegistry<>();
        types.register(CriterionTask.TYPE);
        return Quest.codec(types, new TypeRegistry<>(), false);
    }

    private static String quest(String task) {
        return "{\"title\": \"Q\", \"tasks\": [{\"id\": \"eat\", \"type\": \"customquesting:criterion\"" + task + "}]}";
    }

    private static DecodeError error(String task) {
        return DecodeError.of(
                codec().parse(OPS, JsonParser.parseString(quest(task))).error().orElseThrow());
    }

    // The canonical writer starts from the encoded quest, so decoding and encoding must give back the file. Encoding
    // needs no registries, which ProgressStore's task fingerprints don't have.
    @Test
    void conditionsDecodeWithTheTriggersCodecAndWriteBack() {
        String json = quest(", \"trigger\": \"minecraft:consume_item\","
                + " \"conditions\": {\"item\": {\"items\": \"minecraft:bread\"}}, \"count\": 3");
        Quest quest = codec().parse(OPS, JsonParser.parseString(json)).getOrThrow();

        CounterTask<?> task = (CounterTask<?>) quest.tasks().get(0).value();
        Criterion<?> criterion = ((CriterionTask.Conditions) task.fields()).criterion();
        assertEquals(CriteriaTriggers.CONSUME_ITEM, criterion.trigger());
        assertEquals(3, task.count());
        assertEquals(
                JsonParser.parseString(json),
                codec().encodeStart(JsonOps.INSTANCE, quest).getOrThrow());
    }

    @Test
    void missingConditionsMatchAnyEventAndAreNotWritten() {
        String json = quest(", \"trigger\": \"minecraft:consume_item\"");
        Quest quest = codec().parse(OPS, JsonParser.parseString(json)).getOrThrow();

        CounterTask<?> task = (CounterTask<?>) quest.tasks().get(0).value();
        assertEquals(
                ConsumeItemTrigger.TriggerInstance.usedItem(), ((CriterionTask.Conditions) task.fields()).criterion());
        assertEquals(
                JsonParser.parseString(json),
                codec().encodeStart(JsonOps.INSTANCE, quest).getOrThrow());
    }

    @Test
    void unknownTriggerIsAnErrorAtTrigger() {
        DecodeError error = error(", \"trigger\": \"examplemod:missing\"");

        assertEquals("/tasks/0/trigger", error.path());
        assertEquals(DecodeError.Reason.INVALID_VALUE, error.reason());
    }

    @Test
    void missingTriggerIsAMissingField() {
        DecodeError error = error("");

        assertEquals("/tasks/0/trigger", error.path());
        assertEquals(DecodeError.Reason.MISSING_FIELD, error.reason());
    }

    @Test
    void badConditionsAreAnErrorAtConditions() {
        DecodeError error =
                error(", \"trigger\": \"minecraft:consume_item\", \"conditions\": {\"item\": {\"items\": 5}}");

        assertEquals("/tasks/0/conditions", error.path());
        assertEquals(DecodeError.Reason.INVALID_VALUE, error.reason());
    }

    @Test
    void distinctIsAnErrorAtDistinct() {
        DecodeError error = error(", \"trigger\": \"minecraft:consume_item\", \"distinct\": true");

        assertEquals("/tasks/0/distinct", error.path());
        assertEquals(DecodeError.Reason.INVALID_VALUE, error.reason());
    }
}
