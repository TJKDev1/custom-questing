package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.progress.QuestStates;

// A task started for one player, which its EventSource calls for each event.
abstract class TaskListener<E> {
    final QuestStates.Frontier frontier;
    final int quest;
    boolean stopped;

    TaskListener(QuestStates.Frontier frontier, int quest) {
        this.frontier = frontier;
        this.quest = quest;
    }

    // A reload or a team merge replaces the frontier without stopping the tasks started from it.
    @HotPath
    final boolean isActive() {
        return !stopped && frontier.isListening(quest);
    }

    // Returns whether the task is still active, which it isn't once the event completed its quest.
    abstract boolean fire(boolean fake, E event);
}
