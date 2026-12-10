package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.CounterTask;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.SubmissionTask;
import io.github.tjkdev1.customquesting.resource.HandIn;
import io.github.tjkdev1.customquesting.resource.ResourceType;
import io.github.tjkdev1.customquesting.resource.Store;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.ToLongFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

// How a task type makes progress; see docs/COMPAT.md#task-shapes. The core implements each shape once, and a task type
// supplies only what its shape needs.
public sealed interface TaskShape<T> {
    // The count at which the task is done.
    long target(T task);

    // QuestStates starts a task for each online member when its quest enters the team's frontier, and for a player
    // who logs in. It stops them when the quest leaves the frontier and when the player logs out.
    default void start(QuestStates.Frontier frontier, int quest, Entry<T> task, UUID player) {}

    default void stop(QuestStates.Frontier frontier, int quest, UUID player) {}

    // Does nothing unless the task is one the player hands in.
    default void handIn(ServerPlayer player, QuestStates states, UUID team, int quest, Entry<T> task) {}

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

    // Without consume, the task completes once the stores listed in from hold the amount. Submissions checks it at the
    // end of the tick in which it starts, and of each tick in which the player's inventory or levels change. With
    // consume, the player hands the amount in.
    record Submission<F>(ResourceType<F> resource) implements TaskShape<SubmissionTask<F>> {
        @Override
        public long target(SubmissionTask<F> task) {
            return task.amount();
        }

        @Override
        public void start(QuestStates.Frontier frontier, int quest, Entry<SubmissionTask<F>> task, UUID player) {
            if (!task.value().consume()) {
                Submissions.start(player, new HeldListener<>(this, frontier, quest, task));
            }
        }

        @Override
        public void stop(QuestStates.Frontier frontier, int quest, UUID player) {
            Submissions.stop(player, frontier, quest);
        }

        // Takes what the task still needs if the stores hold all of it. A task that needs nothing, as after a book
        // update that lowered the amount, takes nothing and completes the quest.
        @Override
        public void handIn(
                ServerPlayer player, QuestStates states, UUID team, int quest, Entry<SubmissionTask<F>> task) {
            SubmissionTask<F> value = task.value();
            if (!value.consume()) {
                return;
            }
            long remaining = states.remaining(team, quest, task);
            List<HandIn.Source> sources = new ArrayList<>();
            for (ResourceLocation id : value.from()) {
                Store<F> store = resource.store(id);
                if (store != null) {
                    sources.add((amount, simulate) -> store.extract(player, value.filter(), amount, simulate));
                }
            }
            submit(states, team, quest, task, remaining > 0 ? HandIn.take(sources, remaining) : 0);
        }

        @HotPath
        long count(ServerPlayer player, SubmissionTask<F> task) {
            long held = 0;
            List<ResourceLocation> from = task.from();
            for (int i = 0; i < from.size(); i++) {
                Store<F> store = resource.store(from.get(i));
                if (store != null) {
                    held += store.count(player, task.filter());
                }
            }
            return held;
        }

        // Returns how much of offered the task took, which is no more than it still needs. A task that needs nothing
        // takes nothing and add completes the quest.
        @HotPath
        public long submit(QuestStates states, UUID team, int quest, Entry<?> task, long offered) {
            long remaining = states.remaining(team, quest, task);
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
