package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Unit;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.task.TaskShape;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import org.junit.jupiter.api.Test;

class TypeRegistryTest {
    private static final TaskType<Integer> XP = new TaskType<>(
            id("xp"), Fields.required("levels", ExtraCodecs.POSITIVE_INT), new TaskShape.Manual<>(), false, List.of());
    private static final TaskType<Unit> CHECKMARK =
            new TaskType<>(id("checkmark"), MapCodec.unit(Unit.INSTANCE), new TaskShape.Manual<>(), false, List.of());
    private static final TaskType<Unit> SURVIVE =
            new TaskType<>(id("survive"), MapCodec.unit(Unit.INSTANCE), new TaskShape.Manual<>(), true, List.of());
    private static final TaskType<Unit> TIMED = new TaskType<>(
            id("timed"), MapCodec.unit(Unit.INSTANCE), new TaskShape.Manual<>(), false, List.of("time_limit"));
    private static final RewardType<Integer> POINTS =
            new RewardType<>(id("points"), Fields.required("points", ExtraCodecs.POSITIVE_INT), false, List.of());

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("customquesting", path);
    }

    private static Codec<Quest> codec(boolean experimental) {
        var tasks = new TypeRegistry<TaskType<?>>();
        tasks.register(XP);
        tasks.register(CHECKMARK);
        tasks.register(SURVIVE);
        tasks.register(TIMED);
        tasks.register(
                id("group"),
                entry -> new TaskType<>(
                        id("group"),
                        Fields.required("tasks", Fields.list(entry)),
                        new TaskShape.Manual<>(),
                        false,
                        List.of()));
        var rewards = new TypeRegistry<RewardType<?>>();
        rewards.register(POINTS);
        return Quest.codec(tasks, rewards, experimental);
    }

    private static Quest parse(String json, boolean experimental) {
        return codec(experimental)
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .getOrThrow();
    }

    private static DecodeError error(String json, boolean experimental) {
        return DecodeError.of(codec(experimental)
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .error()
                .orElseThrow());
    }

    private static String quest(String tasks) {
        return "{\"title\":\"Q\",\"tasks\":[" + tasks + "]}";
    }

    @Test
    void entryDecodesItsIdTypeAndFields() {
        Quest quest = parse(quest("{\"id\":\"levels\",\"type\":\"customquesting:xp\",\"levels\":5}"), false);

        assertEquals(List.of(new Entry<>("levels", XP, 5)), quest.tasks());
    }

    @Test
    void entriesEncodeTheirIdTypeAndFields() {
        String json = "{\"title\":\"Q\",\"tasks\":[{\"id\":\"levels\",\"type\":\"customquesting:xp\",\"levels\":5},"
                + "{\"id\":\"ready\",\"type\":\"customquesting:checkmark\"}],"
                + "\"rewards\":[{\"id\":\"cash\",\"type\":\"customquesting:points\",\"points\":3}]}";

        assertEquals(
                JsonParser.parseString(json),
                codec(false).encodeStart(JsonOps.INSTANCE, parse(json, false)).getOrThrow());
    }

    @Test
    void unknownTypeIsAnErrorNamingTheTypeAndPath() {
        assertEquals(
                new DecodeError("/tasks/1/type", DecodeError.Reason.UNKNOWN_TYPE, "customquesting:teleport"),
                error(
                        quest("{\"id\":\"ready\",\"type\":\"customquesting:checkmark\"},"
                                + "{\"id\":\"go\",\"type\":\"customquesting:teleport\"}"),
                        true));
    }

    @Test
    void rewardTypeIsNotATaskType() {
        assertEquals(
                new DecodeError("/tasks/0/type", DecodeError.Reason.UNKNOWN_TYPE, "customquesting:points"),
                error(quest("{\"id\":\"cash\",\"type\":\"customquesting:points\",\"points\":3}"), true));
    }

    @Test
    void duplicateTaskIdIsAnErrorAtTheSecondId() {
        assertEquals(
                new DecodeError("/tasks/2/id", DecodeError.Reason.DUPLICATE_ID, "ready"),
                error(
                        quest("{\"id\":\"ready\",\"type\":\"customquesting:checkmark\"},"
                                + "{\"id\":\"other\",\"type\":\"customquesting:checkmark\"},"
                                + "{\"id\":\"ready\",\"type\":\"customquesting:xp\",\"levels\":1}"),
                        false));
    }

    @Test
    void duplicateRewardIdIsAnError() {
        assertEquals(
                new DecodeError("/rewards/1/id", DecodeError.Reason.DUPLICATE_ID, "cash"),
                error(
                        "{\"title\":\"Q\",\"rewards\":["
                                + "{\"id\":\"cash\",\"type\":\"customquesting:points\",\"points\":3},"
                                + "{\"id\":\"cash\",\"type\":\"customquesting:points\",\"points\":4}]}",
                        false));
    }

    @Test
    void rewardIdUsedByATaskIsAnError() {
        assertEquals(
                new DecodeError("/rewards/0/id", DecodeError.Reason.DUPLICATE_ID, "one"),
                error(
                        "{\"title\":\"Q\",\"tasks\":[{\"id\":\"one\",\"type\":\"customquesting:checkmark\"}],"
                                + "\"rewards\":[{\"id\":\"one\",\"type\":\"customquesting:points\",\"points\":3}]}",
                        false));
    }

    @Test
    void errorInATypesFieldCarriesTheFullPath() {
        DecodeError error = error(
                quest("{\"id\":\"ready\",\"type\":\"customquesting:checkmark\"},"
                        + "{\"id\":\"levels\",\"type\":\"customquesting:xp\",\"levels\":0}"),
                false);

        assertEquals("/tasks/1/levels", error.path());
        assertEquals(DecodeError.Reason.INVALID_VALUE, error.reason());
    }

    @Test
    void missingTypeFieldIsAMissingField() {
        assertEquals(
                new DecodeError("/tasks/0/levels", DecodeError.Reason.MISSING_FIELD, ""),
                error(quest("{\"id\":\"levels\",\"type\":\"customquesting:xp\"}"), false));
    }

    @Test
    void missingIdIsAMissingField() {
        assertEquals(
                new DecodeError("/tasks/0/id", DecodeError.Reason.MISSING_FIELD, ""),
                error(quest("{\"type\":\"customquesting:checkmark\"}"), false));
    }

    @Test
    void missingTypeIsAMissingField() {
        assertEquals(
                new DecodeError("/tasks/0/type", DecodeError.Reason.MISSING_FIELD, ""),
                error(quest("{\"id\":\"ready\"}"), false));
    }

    @Test
    void idOutsideTheKeyCharactersIsInvalid() {
        DecodeError error = error(quest("{\"id\":\"Ready\",\"type\":\"customquesting:checkmark\"}"), false);

        assertEquals("/tasks/0/id", error.path());
        assertEquals(DecodeError.Reason.INVALID_VALUE, error.reason());
    }

    @Test
    void entryThatIsNotAnObjectIsInvalidAtItsIndex() {
        DecodeError error = error(quest("\"ready\""), false);

        assertEquals("/tasks/0", error.path());
        assertEquals(DecodeError.Reason.INVALID_VALUE, error.reason());
    }

    @Test
    void experimentalTypeInAStableBookIsAnErrorSayingToSetTheFlag() {
        assertEquals(
                new DecodeError("/tasks/0/type", DecodeError.Reason.EXPERIMENTAL_TYPE, "customquesting:survive"),
                error(quest("{\"id\":\"live\",\"type\":\"customquesting:survive\"}"), false));
    }

    @Test
    void experimentalTypeDecodesInAnExperimentalBook() {
        Quest quest = parse(quest("{\"id\":\"live\",\"type\":\"customquesting:survive\"}"), true);

        assertEquals(SURVIVE, quest.tasks().getFirst().type());
    }

    @Test
    void experimentalFieldInAStableBookIsAnErrorAtTheField() {
        assertEquals(
                new DecodeError("/tasks/0/time_limit", DecodeError.Reason.EXPERIMENTAL_FIELD, "time_limit"),
                error(quest("{\"id\":\"rush\",\"type\":\"customquesting:timed\",\"time_limit\":20}"), false));
    }

    @Test
    void typeWithExperimentalFieldDecodesInAStableBookWithoutTheField() {
        Quest quest = parse(quest("{\"id\":\"rush\",\"type\":\"customquesting:timed\"}"), false);

        assertEquals(TIMED, quest.tasks().getFirst().type());
    }

    @Test
    void experimentalFieldDecodesInAnExperimentalBook() {
        Quest quest = parse(quest("{\"id\":\"rush\",\"type\":\"customquesting:timed\",\"time_limit\":20}"), true);

        assertEquals(TIMED, quest.tasks().getFirst().type());
    }

    @Test
    void nestedExperimentalTypeInAStableBookIsAnError() {
        assertEquals(
                new DecodeError(
                        "/tasks/0/tasks/0/type", DecodeError.Reason.EXPERIMENTAL_TYPE, "customquesting:survive"),
                error(
                        quest("{\"id\":\"all\",\"type\":\"customquesting:group\","
                                + "\"tasks\":[{\"id\":\"live\",\"type\":\"customquesting:survive\"}]}"),
                        false));
    }

    @Test
    void nestedExperimentalTypeDecodesInAnExperimentalBook() {
        Quest quest = parse(
                quest("{\"id\":\"all\",\"type\":\"customquesting:group\","
                        + "\"tasks\":[{\"id\":\"live\",\"type\":\"customquesting:survive\"}]}"),
                true);

        assertEquals(
                List.of(new Entry<>("live", SURVIVE, Unit.INSTANCE)),
                quest.tasks().getFirst().value());
    }

    @Test
    void registeringATypeIdTwiceThrows() {
        var tasks = new TypeRegistry<TaskType<?>>();
        tasks.register(CHECKMARK);

        assertThrows(
                IllegalArgumentException.class,
                () -> tasks.register(new TaskType<>(
                        id("checkmark"), MapCodec.unit(Unit.INSTANCE), new TaskShape.Manual<>(), false, List.of())));
    }
}
