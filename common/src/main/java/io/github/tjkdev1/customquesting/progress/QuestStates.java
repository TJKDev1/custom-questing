package io.github.tjkdev1.customquesting.progress;

import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.task.TaskShape;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.ints.IntSets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

// Each team's quest states, computed from the index and the team's progress when asked for. The only state kept is
// each online team's frontier: the quests that are available and incomplete. Completing or resetting a quest updates
// the frontier through that quest's dependents alone. See docs/DESIGN.md#scale.
public final class QuestStates {
    private final QuestIndex index;
    private final ProgressStore store;
    private final QuestEvents events;
    private long visits;

    QuestStates(QuestIndex index, ProgressStore store, QuestEvents events) {
        this.index = index;
        this.store = store;
        this.events = events;
    }

    public static QuestStates of(MinecraftServer server, QuestIndex index) {
        return of(ProgressStore.get(server), index);
    }

    // The first call with a new index, as after a reload, migrates the progress to it and restarts the online players'
    // tasks from it.
    public static QuestStates of(ProgressStore store, QuestIndex index) {
        QuestStates states = new QuestStates(index, store, QuestEvents.INSTANCE);
        if (store.migrate(index)) {
            for (UUID player : new ArrayList<>(store.started.keySet())) {
                states.loggedIn(teamOf(store, player), player);
            }
        }
        return states;
    }

    public UUID team(UUID player) {
        return teamOf(store, player);
    }

    public boolean isComplete(UUID team, int quest) {
        return store.team(team).isComplete(index.id(quest));
    }

    // Incomplete, with its dependencies met. A quest the index marks as locked for good never is.
    public boolean isAvailable(UUID team, int quest) {
        return isAvailable(store.team(team), quest);
    }

    public boolean isLocked(UUID team, int quest) {
        TeamProgress progress = store.team(team);
        return !progress.isComplete(index.id(quest)) && !isAvailable(progress, quest);
    }

    // A hidden quest shows once it's available, and a secret quest once it's complete.
    public boolean isVisible(UUID team, int quest) {
        TeamProgress progress = store.team(team);
        boolean complete = progress.isComplete(index.id(quest));
        return switch (index.quest(quest).visibility()) {
            case VISIBLE, LOCKED -> true;
            case HIDDEN -> complete || isAvailable(progress, quest);
            case SECRET -> complete;
        };
    }

    // Builds the frontier if the team has none, or has one from an index that a reload has since replaced.
    public IntSet frontier(UUID team) {
        return IntSets.unmodifiable(frontierOf(team, store.team(team)).quests);
    }

    // Starts the tasks of the team's frontier for the player, and stops any started for them from another frontier.
    public void loggedIn(UUID team, UUID player) {
        Frontier frontier = frontierOf(team, store.team(team));
        Frontier old = store.started.get(player);
        if (old == frontier) {
            return;
        }
        if (old != null) {
            detach(old, player);
        }
        frontier.online.add(player);
        store.started.put(player, frontier);
        startAll(frontier, player);
    }

    public static void loggedOut(MinecraftServer server, UUID player) {
        loggedOut(ProgressStore.get(server), player);
    }

    public static void loggedOut(ProgressStore store, UUID player) {
        Frontier frontier = store.started.remove(player);
        if (frontier != null) {
            detach(frontier, player);
        }
    }

    // Moves an online player's tasks to the team the store now records for them. Call after a team change or merge.
    public static void teamChanged(ProgressStore store, UUID player) {
        Frontier frontier = store.started.get(player);
        if (frontier != null) {
            frontier.states.loggedIn(teamOf(store, player), player);
        }
    }

    public long count(UUID team, int quest, Entry<?> task) {
        return store.team(team).count(index.id(quest), task.id());
    }

    // Negative after a book update that lowered the task's target below its count.
    public long remaining(UUID team, int quest, Entry<?> task) {
        return target(task) - count(team, quest, task);
    }

    // Adds to a task's count, up to the count at which the task is done, and completes the quest once its tasks are
    // done.
    @HotPath
    public void add(UUID team, UUID player, int quest, Entry<?> task, long amount) {
        TeamProgress progress = incomplete(team, quest, task);
        ResourceLocation id = index.id(quest);
        long remaining = target(task) - progress.count(id, task.id());
        if (remaining <= 0) {
            completeIfDone(team, player, quest, progress);
            return;
        }
        boolean started = !progress.hasProgress(id);
        progressed(
                team, player, quest, task, progress, started, progress.add(id, task.id(), Math.min(amount, remaining)));
    }

    // Counts the key if the task hasn't seen it before.
    @HotPath
    public void addDistinct(UUID team, UUID player, int quest, Entry<?> task, ResourceLocation key) {
        TeamProgress progress = incomplete(team, quest, task);
        ResourceLocation id = index.id(quest);
        if (progress.count(id, task.id()) >= target(task)) {
            completeIfDone(team, player, quest, progress);
            return;
        }
        boolean started = !progress.hasProgress(id);
        if (progress.addDistinct(id, task.id(), key)) {
            progressed(team, player, quest, task, progress, started, progress.count(id, task.id()));
        }
    }

    // For admin commands, so no player caused it and the quest needn't be available.
    public void complete(UUID team, int quest) {
        complete(team, null, quest);
    }

    private void complete(UUID team, @Nullable UUID player, int quest) {
        TeamProgress progress = store.team(team);
        ResourceLocation id = index.id(quest);
        if (progress.isComplete(id)) {
            return;
        }
        progress.complete(id);
        Frontier frontier = onlineFrontier(team, progress);
        if (frontier != null) {
            if (frontier.quests.remove(quest)) {
                stopEverywhere(frontier, quest);
            }
            IntList dependents = index.dependents(quest);
            for (int i = 0; i < dependents.size(); i++) {
                int dependent = dependents.getInt(i);
                visits++;
                if (isAvailable(progress, dependent) && frontier.quests.add(dependent)) {
                    startEverywhere(frontier, dependent);
                }
            }
        }
        events.completed(team, player, id);
    }

    // Drops the quest's completion and task progress. Quests that depend on it keep theirs, but leave the frontier
    // if they're no longer available.
    public void reset(UUID team, int quest) {
        TeamProgress progress = store.team(team);
        ResourceLocation id = index.id(quest);
        if (!progress.reset(id)) {
            return;
        }
        Frontier frontier = onlineFrontier(team, progress);
        if (frontier != null) {
            if (isAvailable(progress, quest) && frontier.quests.add(quest)) {
                startEverywhere(frontier, quest);
            }
            IntList dependents = index.dependents(quest);
            for (int i = 0; i < dependents.size(); i++) {
                int dependent = dependents.getInt(i);
                visits++;
                if (!isAvailable(progress, dependent) && frontier.quests.remove(dependent)) {
                    stopEverywhere(frontier, dependent);
                }
            }
        }
        events.reset(team, id);
    }

    // Each dependent and dependency looked at since this was created, so tests can check that completing a quest
    // costs the size of its neighborhood, not of the book.
    long visits() {
        return visits;
    }

    @HotPath
    private TeamProgress incomplete(UUID team, int quest, Entry<?> task) {
        TeamProgress progress = store.team(team);
        if (progress.isComplete(index.id(quest))) {
            throw new IllegalStateException("Task " + task.id() + " of " + index.id(quest) + " progressed for team "
                    + team + ", which has completed the quest; only tasks on the frontier listen for events");
        }
        return progress;
    }

    @HotPath
    private void progressed(
            UUID team, UUID player, int quest, Entry<?> task, TeamProgress progress, boolean started, long count) {
        ResourceLocation id = index.id(quest);
        if (started) {
            events.started(team, player, id);
        }
        events.taskProgressed(team, player, id, task.id(), count);
        completeIfDone(team, player, quest, progress);
    }

    // A count kept across a book update can already be done before the task progresses.
    @HotPath
    private void completeIfDone(UUID team, UUID player, int quest, TeamProgress progress) {
        if (tasksDone(progress, quest)) {
            complete(team, player, quest);
        }
    }

    // A dependency that isn't in the index never counts as complete, even if the team completed it before it was
    // removed from the book.
    private boolean isAvailable(TeamProgress progress, int quest) {
        return !index.isLocked(quest)
                && !progress.isComplete(index.id(quest))
                && index.quest(quest).dependencies().isMet(dependency -> {
                    visits++;
                    return index.indexOf(dependency) >= 0 && progress.isComplete(dependency);
                });
    }

    @HotPath
    private boolean tasksDone(TeamProgress progress, int quest) {
        Quest definition = index.quest(quest);
        boolean any = definition.tasksRequired() == Quest.TasksRequired.ANY;
        ResourceLocation id = index.id(quest);
        List<Entry<?>> tasks = definition.tasks();
        for (int i = 0; i < tasks.size(); i++) {
            Entry<?> task = tasks.get(i);
            boolean done = progress.count(id, task.id()) >= target(task);
            if (done == any) {
                return any;
            }
        }
        return !any;
    }

    // The team's frontier if a member is online, rebuilt if a reload has replaced the index since.
    private @Nullable Frontier onlineFrontier(UUID team, TeamProgress progress) {
        return progress.frontier == null ? null : frontierOf(team, progress);
    }

    // A rebuilt frontier restarts its online members' tasks from the new index.
    private Frontier frontierOf(UUID team, TeamProgress progress) {
        Frontier old = progress.frontier;
        if (old != null && old.index == index) {
            return old;
        }
        Frontier frontier = new Frontier(this, team, progress);
        for (int quest = 0; quest < index.size(); quest++) {
            if (isAvailable(progress, quest)) {
                frontier.quests.add(quest);
            }
        }
        progress.frontier = frontier;
        if (old != null) {
            for (UUID player : old.online) {
                stopAll(old, player);
                frontier.online.add(player);
                store.started.put(player, frontier);
                startAll(frontier, player);
            }
            old.online.clear();
        }
        return frontier;
    }

    static UUID teamOf(ProgressStore store, UUID player) {
        return store.teamOf(player);
    }

    // Stops the player's tasks, and drops the frontier once no member is online.
    private static void detach(Frontier frontier, UUID player) {
        stopAll(frontier, player);
        frontier.online.remove(player);
        if (frontier.online.isEmpty() && frontier.progress.frontier == frontier) {
            frontier.progress.frontier = null;
        }
    }

    private static void startAll(Frontier frontier, UUID player) {
        IntIterator quests = frontier.quests.iterator();
        while (quests.hasNext()) {
            startTasks(frontier, quests.nextInt(), player);
        }
    }

    private static void stopAll(Frontier frontier, UUID player) {
        IntIterator quests = frontier.quests.iterator();
        while (quests.hasNext()) {
            stopTasks(frontier, quests.nextInt(), player);
        }
    }

    private static void startEverywhere(Frontier frontier, int quest) {
        for (UUID player : frontier.online) {
            startTasks(frontier, quest, player);
        }
    }

    private static void stopEverywhere(Frontier frontier, int quest) {
        for (UUID player : frontier.online) {
            stopTasks(frontier, quest, player);
        }
    }

    private static void startTasks(Frontier frontier, int quest, UUID player) {
        List<Entry<?>> tasks = frontier.index.quest(quest).tasks();
        for (int i = 0; i < tasks.size(); i++) {
            start(frontier, quest, tasks.get(i), player);
        }
    }

    private static void stopTasks(Frontier frontier, int quest, UUID player) {
        List<Entry<?>> tasks = frontier.index.quest(quest).tasks();
        for (int i = 0; i < tasks.size(); i++) {
            shape(tasks.get(i)).stop(frontier, quest, player);
        }
    }

    private static <T> void start(Frontier frontier, int quest, Entry<T> task, UUID player) {
        shape(task).start(frontier, quest, task, player);
    }

    @HotPath
    private static <T> long target(Entry<T> task) {
        return shape(task).target(task.value());
    }

    @HotPath
    private static <T> TaskShape<T> shape(Entry<T> task) {
        return switch (task.type()) {
            case TaskType<T> type -> type.shape();
            case RewardType<T> type ->
                throw new IllegalStateException("Reward type " + type.id() + " in the tasks of a quest; Quest.codec"
                        + " decodes tasks with the task types only");
        };
    }

    // The quests that are available and incomplete for one team, built from one index, and the team's members whose
    // tasks are started.
    public static final class Frontier {
        private final QuestStates states;
        private final UUID team;
        private final TeamProgress progress;
        final QuestIndex index;
        // Indexes into index.
        final IntOpenHashSet quests = new IntOpenHashSet();
        final List<UUID> online = new ArrayList<>();

        Frontier(QuestStates states, UUID team, TeamProgress progress) {
            this.states = states;
            this.team = team;
            this.progress = progress;
            this.index = states.index;
        }

        public QuestStates states() {
            return states;
        }

        public UUID team() {
            return team;
        }

        // False once the quest has left it, once a reload or team merge has replaced it, and once the progress has
        // migrated to a newer book, whose task definitions the counts now follow.
        @HotPath
        public boolean isListening(int quest) {
            return progress.frontier == this && states.store.isMigratedTo(index) && quests.contains(quest);
        }
    }
}
