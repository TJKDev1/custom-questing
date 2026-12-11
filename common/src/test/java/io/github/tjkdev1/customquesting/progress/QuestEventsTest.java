package io.github.tjkdev1.customquesting.progress;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class QuestEventsTest {
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final ResourceLocation QUEST = ResourceLocation.fromNamespaceAndPath("examplepack", "start/iron");

    @Test
    void unsubscribingStopsOnlyThatListener() {
        QuestEvents events = new QuestEvents();
        List<String> heard = new ArrayList<>();
        QuestEvents.Listener first = new QuestEvents.Listener() {
            @Override
            public void started(UUID team, UUID player, ResourceLocation quest) {
                heard.add("first " + quest);
            }
        };
        QuestEvents.Listener second = new QuestEvents.Listener() {
            @Override
            public void started(UUID team, UUID player, ResourceLocation quest) {
                heard.add("second " + quest);
            }
        };
        events.subscribe(first);
        events.subscribe(second);

        events.unsubscribe(first);
        events.started(TEAM, PLAYER, QUEST);

        assertEquals(List.of("second examplepack:start/iron"), heard);
    }
}
