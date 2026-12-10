package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.CounterTask;
import io.github.tjkdev1.customquesting.quest.Entry;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.ToLongFunction;

// How a task type makes progress; see docs/COMPAT.md#task-shapes. The core implements each shape once, and a task type
// supplies only what its shape needs.
public sealed interface TaskShape<T> {
    // The count at which the task is done.
    long target(T task);

    // QuestStates starts a task for each online member when its quest enters the team's frontier, and for a player
    // who logs in. It stops them when the quest leaves the frontier and when the player logs out.
    default void start(QuestStates.Frontier frontier, int quest, Entry<T> task, UUID player) {}

    default void stop(QuestStates.Frontier frontier, int quest, UUID player) {}

    // filter tests the type's own fields against an event.
    record Counter<F, E>(CounterSource<E> source, BiPredicate<F, ? super E> filter)
            implements TaskShape<CounterTask<F>> {
        @Override
        public long target(CounterTask<F> task) {
            return task.count();
        }

        @Override
        public void start(QuestStates.Frontier frontier, int quest, Entry<CounterTask<F>> task, UUID player) {
            source.start(player, new CounterListener<>(this, frontier, quest, task));
        }

        @Override
        public void stop(QuestStates.Frontier frontier, int quest, UUID player) {
            source.stop(player, frontier, quest);
        }
    }

    // The task completes when a member's value reaches target. Reading the value comes with the first threshold task
    // types, in #109.
    record Threshold<T>(ToLongFunction<T> target) implements TaskShape<T> {
        @Override
        public long target(T task) {
            return target.applyAsLong(task);
        }

        // The task's progress is the highest value a member has reached. A count kept across a book update that lowered
        // the target is already done, and add completes the quest.
        public void update(QuestStates states, UUID team, int quest, Entry<T> task, long value) {
            long count = states.count(team, quest, task);
            if (value > count || count >= target(task.value())) {
                states.add(team, quest, task, Math.max(0, value - count));
            }
        }
    }

    // amount gives how much of the resource completes the task. Resource types and filters come in #107.
    record Submission<T>(ToLongFunction<T> amount) implements TaskShape<T> {
        @Override
        public long target(T task) {
            return amount.applyAsLong(task);
        }

        // Returns how much of offered the task took, which is no more than it still needs. A task that needs nothing,
        // as after a book update that lowered the amount, takes nothing and add completes the quest.
        public long submit(QuestStates states, UUID team, int quest, Entry<T> task, long offered) {
            long remaining = target(task.value()) - states.count(team, quest, task);
            long taken = Math.max(0, Math.min(offered, remaining));
            if (taken > 0 || remaining <= 0) {
                states.add(team, quest, task, taken);
            }
            return taken;
        }
    }

    record Manual<T>() implements TaskShape<T> {
        @Override
        public long target(T task) {
            return 1;
        }

        public void check(QuestStates states, UUID team, int quest, Entry<?> task) {
            states.add(team, quest, task, 1);
        }
    }
}
