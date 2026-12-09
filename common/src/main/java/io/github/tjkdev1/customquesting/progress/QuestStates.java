package io.github.tjkdev1.customquesting.progress;

import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.ints.IntSets;
import java.util.List;
import java.util.UUID;
import java.util.function.ToLongFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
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
        ProgressStore store = ProgressStore.get(server);
        store.migrate(index);
        return new QuestStates(index, store, QuestEvents.INSTANCE);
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
        return IntSets.unmodifiable(frontierOf(store.team(team)).quests());
    }

    public void loggedIn(UUID team) {
        frontierOf(store.team(team));
    }

    // Drops the frontier of the player's team unless another member is still online.
    public static void loggedOut(MinecraftServer server, UUID player) {
        loggedOut(
                ProgressStore.get(server),
                player,
                server.getPlayerList().getPlayers().stream()
                        .map(ServerPlayer::getUUID)
                        .toList());
    }

    // online may include the player.
    static void loggedOut(ProgressStore store, UUID player, List<UUID> online) {
        UUID team = teamOf(store, player);
        for (UUID other : online) {
            if (!other.equals(player) && teamOf(store, other).equals(team)) {
                return;
            }
        }
        store.team(team).frontier = null;
    }

    // Adds to a task's count, and completes the quest once its tasks are done. target gives the count at which a task
    // is done; each task shape supplies its own.
    public void add(UUID team, int quest, String task, long amount, ToLongFunction<Entry<?>> target) {
        TeamProgress progress = store.team(team);
        ResourceLocation id = index.id(quest);
        if (progress.isComplete(id)) {
            throw new IllegalStateException("Task " + task + " of " + id + " progressed for team " + team
                    + ", which has completed the quest; only tasks on the frontier listen for events");
        }
        boolean started = !progress.hasProgress(id);
        long count = progress.add(id, task, amount);
        if (started) {
            events.started(team, id);
        }
        events.taskProgressed(team, id, task, count);
        if (tasksDone(progress, quest, target)) {
            complete(team, quest);
        }
    }

    // Admin commands use this as well as task progress, so the quest needn't be available.
    public void complete(UUID team, int quest) {
        TeamProgress progress = store.team(team);
        ResourceLocation id = index.id(quest);
        if (progress.isComplete(id)) {
            return;
        }
        progress.complete(id);
        Frontier frontier = currentFrontier(progress);
        if (frontier != null) {
            frontier.quests().remove(quest);
            IntList dependents = index.dependents(quest);
            for (int i = 0; i < dependents.size(); i++) {
                int dependent = dependents.getInt(i);
                visits++;
                if (isAvailable(progress, dependent)) {
                    frontier.quests().add(dependent);
                }
            }
        }
        events.completed(team, id);
    }

    // Drops the quest's completion and task progress. Quests that depend on it keep theirs, but leave the frontier
    // if they're no longer available.
    public void reset(UUID team, int quest) {
        TeamProgress progress = store.team(team);
        ResourceLocation id = index.id(quest);
        if (!progress.reset(id)) {
            return;
        }
        Frontier frontier = currentFrontier(progress);
        if (frontier != null) {
            if (isAvailable(progress, quest)) {
                frontier.quests().add(quest);
            }
            IntList dependents = index.dependents(quest);
            for (int i = 0; i < dependents.size(); i++) {
                int dependent = dependents.getInt(i);
                visits++;
                if (!isAvailable(progress, dependent)) {
                    frontier.quests().remove(dependent);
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

    static UUID teamOf(ProgressStore store, UUID player) {
        return store.lastTeam(player).orElse(player);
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

    private boolean tasksDone(TeamProgress progress, int quest, ToLongFunction<Entry<?>> target) {
        Quest definition = index.quest(quest);
        boolean any = definition.tasksRequired() == Quest.TasksRequired.ANY;
        ResourceLocation id = index.id(quest);
        for (Entry<?> task : definition.tasks()) {
            boolean done = progress.count(id, task.id()) >= target.applyAsLong(task);
            if (done == any) {
                return any;
            }
        }
        return !any;
    }

    private Frontier frontierOf(TeamProgress progress) {
        Frontier frontier = currentFrontier(progress);
        if (frontier == null) {
            IntOpenHashSet quests = new IntOpenHashSet();
            for (int quest = 0; quest < index.size(); quest++) {
                if (isAvailable(progress, quest)) {
                    quests.add(quest);
                }
            }
            frontier = new Frontier(index, quests);
            progress.frontier = frontier;
        }
        return frontier;
    }

    // Null if the team has no frontier, or has one built from an older index.
    private @Nullable Frontier currentFrontier(TeamProgress progress) {
        Frontier frontier = progress.frontier;
        return frontier != null && frontier.index() == index ? frontier : null;
    }

    // quests holds indexes into index.
    record Frontier(QuestIndex index, IntOpenHashSet quests) {}
}
