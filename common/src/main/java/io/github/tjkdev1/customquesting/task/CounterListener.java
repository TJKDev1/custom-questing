package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.CounterTask;
import io.github.tjkdev1.customquesting.quest.Entry;
import java.util.UUID;

// A counter task started for one player.
final class CounterListener<F, E> {
    private final TaskShape.Counter<F, E> shape;
    final QuestStates.Frontier frontier;
    final int quest;
    private final Entry<CounterTask<F>> task;
    boolean stopped;

    CounterListener(
            TaskShape.Counter<F, E> shape, QuestStates.Frontier frontier, int quest, Entry<CounterTask<F>> task) {
        this.shape = shape;
        this.frontier = frontier;
        this.quest = quest;
        this.task = task;
    }

    // A reload or a team merge replaces the frontier without stopping the tasks started from it.
    @HotPath
    boolean isActive() {
        return !stopped && frontier.isListening(quest);
    }

    // Returns whether the task is still active, which it isn't once the event completed its quest.
    @HotPath
    boolean fire(UUID player, boolean fake, E event) {
        if (!isActive()) {
            return false;
        }
        CounterTask<F> counter = task.value();
        if ((fake && !counter.automation()) || !shape.filter().test(counter.fields(), event)) {
            return true;
        }
        if (counter.distinct()) {
            frontier.states()
                    .addDistinct(
                            frontier.team(), player, quest, task, shape.source().key(event));
        } else {
            frontier.states().add(frontier.team(), player, quest, task, 1);
        }
        return isActive();
    }
}
