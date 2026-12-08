package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.List;
import org.junit.jupiter.api.Test;

class QuestTest {
    private static final Codec<Quest> CODEC = Quest.codec(new TypeRegistry<>(), new TypeRegistry<>(), false);

    private static Quest parse(String json) {
        return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Test
    void leftOutFieldsTakeTheirDefaults() {
        Quest quest = parse("{\"title\":\"Start\"}");

        assertEquals(new QuestText.Literal("Start"), quest.title());
        assertNull(quest.subtitle());
        assertNull(quest.icon());
        assertEquals(new Quest.Position(0, 0), quest.position());
        assertNull(quest.shape());
        assertEquals(1.0F, quest.size());
        assertEquals(new Dependencies.All(List.of()), quest.dependencies());
        assertEquals(Visibility.VISIBLE, quest.visibility());
        assertNull(quest.description());
        assertEquals(Quest.TasksRequired.ALL, quest.tasksRequired());
        assertEquals(List.of(), quest.tasks());
        assertEquals(List.of(), quest.rewards());
        assertEquals(false, quest.optional());
        assertNull(quest.claim());
        assertEquals(List.of(), quest.previousIds());
        assertNull(quest.notes());
    }

    @Test
    void questWithEveryFieldEncodesBackToTheSameValues() {
        String json = "{\"title\":\"Start\",\"subtitle\":{\"translate\":\"examplepack.start\"},"
                + "\"icon\":\"minecraft:oak_log\",\"position\":[4.5,-2.0],\"shape\":\"diamond\",\"size\":1.5,"
                + "\"dependencies\":{\"any\":[\"examplepack:start/wood\"]},\"visibility\":\"secret\","
                + "\"description\":\"Chop a tree.\",\"tasks_required\":\"any\",\"optional\":true,\"claim\":\"auto\","
                + "\"previous_ids\":[\"examplepack:old/wood\"],\"notes\":\"Ask Sam.\"}";

        assertEquals(
                JsonParser.parseString(json),
                CODEC.encodeStart(JsonOps.INSTANCE, parse(json)).getOrThrow());
    }

    @Test
    void positionAtTheOriginIsLeftOutWhenEncoding() {
        assertEquals(
                JsonParser.parseString("{\"title\":\"Start\"}"),
                CODEC.encodeStart(JsonOps.INSTANCE, parse("{\"title\":\"Start\",\"position\":[0,0]}"))
                        .getOrThrow());
    }

    @Test
    void decodingTheSameFileTwiceGivesEqualQuests() {
        String json = "{\"title\":\"Start\",\"position\":[4,2]}";

        assertEquals(parse(json), parse(json));
    }

    @Test
    void positionNeedsTwoNumbers() {
        DecodeError error = BookTest.error(CODEC, "{\"title\":\"Start\",\"position\":[1,2,3]}");

        assertEquals("/position", error.path());
        assertEquals(DecodeError.Reason.INVALID_VALUE, error.reason());
    }

    @Test
    void sizeMustBePositive() {
        assertEquals(
                "/size",
                BookTest.error(CODEC, "{\"title\":\"Start\",\"size\":0}").path());
    }

    @Test
    void previousIdListedTwiceIsAnError() {
        DecodeError error = BookTest.error(
                CODEC, "{\"title\":\"Start\",\"previous_ids\":[\"examplepack:a/b\",\"examplepack:a/b\"]}");

        assertEquals("/previous_ids", error.path());
        assertEquals("examplepack:a/b is listed twice", error.value());
    }

    @Test
    void emptyTaskListDecodesWithoutRegisteredTypes() {
        assertEquals(
                List.of(),
                parse("{\"title\":\"Start\",\"tasks\":[],\"rewards\":[]}").tasks());
    }

    @Test
    void anyTaskIsAnUnknownTypeWhileNoTypeIsRegistered() {
        assertEquals(
                new DecodeError("/tasks/0/type", DecodeError.Reason.UNKNOWN_TYPE, "customquesting:checkmark"),
                BookTest.error(
                        CODEC,
                        "{\"title\":\"Start\",\"tasks\":[{\"id\":\"ready\",\"type\":\"customquesting:checkmark\"}]}"));
    }
}
