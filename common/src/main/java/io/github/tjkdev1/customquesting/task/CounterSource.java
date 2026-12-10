package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.progress.QuestStates;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// Where a counter task type's events come from. TaskShape.Counter starts and stops each player's tasks through it.
public abstract sealed class CounterSource<E> permits EventSource, CriterionTaskTracker {
    abstract void start(UUID player, CounterListener<?, E> listener);

    // Stops the tasks of the quest that were started from frontier.
    abstract void stop(UUID player, QuestStates.Frontier frontier, int quest);

    // What an event is about, such as the block broken, which a distinct task counts once. Null if the source can't
    // tell, in which case a distinct task counts every event.
    abstract @Nullable ResourceLocation key(E event);
}
