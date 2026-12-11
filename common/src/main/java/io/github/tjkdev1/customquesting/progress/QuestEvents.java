package io.github.tjkdev1.customquesting.progress;

import java.util.Arrays;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// The server's one stream of quest events; see docs/COMPAT.md#quest-events. It moves to ..api.. with its first
// consumer outside our jar. compat/kubejs ships inside it, so it doesn't count.
public final class QuestEvents {
    public static final QuestEvents INSTANCE = new QuestEvents();

    // An array, so that publishing an event loops without an iterator.
    private Listener[] listeners = new Listener[0];

    QuestEvents() {}

    public void subscribe(Listener listener) {
        listeners = Arrays.copyOf(listeners, listeners.length + 1);
        listeners[listeners.length - 1] = listener;
    }

    public void unsubscribe(Listener listener) {
        listeners = Arrays.stream(listeners)
                .filter(other -> !other.equals(listener))
                .toArray(Listener[]::new);
    }

    void started(UUID team, UUID player, ResourceLocation quest) {
        for (Listener listener : listeners) {
            listener.started(team, player, quest);
        }
    }

    void taskProgressed(UUID team, UUID player, ResourceLocation quest, String task, long count) {
        for (Listener listener : listeners) {
            listener.taskProgressed(team, player, quest, task, count);
        }
    }

    void completed(UUID team, @Nullable UUID player, ResourceLocation quest) {
        for (Listener listener : listeners) {
            listener.completed(team, player, quest);
        }
    }

    // Claims belong to the player, not the team.
    public void claimed(UUID player, RewardKey reward) {
        for (Listener listener : listeners) {
            listener.claimed(player, reward);
        }
    }

    void reset(UUID team, ResourceLocation quest) {
        for (Listener listener : listeners) {
            listener.reset(team, quest);
        }
    }

    // A quest starts with its first task progress. player is the member whose task progressed, and is null for a
    // completion no single player caused, as by an admin command. A reset never has one.
    public interface Listener {
        default void started(UUID team, UUID player, ResourceLocation quest) {}

        default void taskProgressed(UUID team, UUID player, ResourceLocation quest, String task, long count) {}

        default void completed(UUID team, @Nullable UUID player, ResourceLocation quest) {}

        default void claimed(UUID player, RewardKey reward) {}

        default void reset(UUID team, ResourceLocation quest) {}
    }
}
