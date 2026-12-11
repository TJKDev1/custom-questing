package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

// Where a counter task type's events come from, such as a loader's block-break event. Holds the tasks started for
// each player. Runs on the server thread only.
public final class EventSource<E> extends CounterSource<E> {
    private final Function<? super E, ResourceLocation> key;
    private final Object2ObjectOpenHashMap<UUID, Started<E>> listeners = new Object2ObjectOpenHashMap<>();

    // key says what an event is about, such as the block broken, which a distinct task counts once.
    public EventSource(Function<? super E, ResourceLocation> key) {
        this.key = key;
    }

    // A benchmark can't build a ServerPlayer without a server, so CounterTaskBenchmark measures fire(UUID, boolean, E),
    // which does the work.
    @HotPath
    public void fire(ServerPlayer player, E event) {
        if (!player.isSpectator()) {
            fire(player.getUUID(), Platform.CURRENT.isFakePlayer(player), event);
        }
    }

    // A fake player counts for the player whose UUID it has.
    @HotPath
    void fire(UUID player, boolean fake, E event) {
        Started<E> started = listeners.get(player);
        if (started == null) {
            return;
        }
        started.firing++;
        // Tasks that the event starts, by completing a quest, wait for the next event.
        int size = started.size();
        boolean stopped = false;
        for (int i = 0; i < size; i++) {
            stopped |= !started.get(i).fire(fake, event);
        }
        started.firing--;
        if (stopped) {
            compact(player, started);
        }
    }

    @HotPath
    boolean isStarted(UUID player) {
        return listeners.containsKey(player);
    }

    @Override
    ResourceLocation key(E event) {
        return key.apply(event);
    }

    @Override
    void start(UUID player, TaskListener<E> listener) {
        Started<E> started = listeners.get(player);
        if (started == null) {
            started = new Started<>();
            listeners.put(player, started);
        }
        started.add(listener);
    }

    @Override
    void stop(UUID player, QuestStates.Frontier frontier, int quest) {
        Started<E> started = listeners.get(player);
        if (started == null) {
            return;
        }
        for (int i = 0; i < started.size(); i++) {
            TaskListener<E> listener = started.get(i);
            if (listener.frontier == frontier && listener.quest == quest) {
                listener.stopped = true;
            }
        }
        compact(player, started);
    }

    private void compact(UUID player, Started<E> started) {
        if (started.firing > 0) {
            return;
        }
        int kept = 0;
        for (int i = 0; i < started.size(); i++) {
            TaskListener<E> listener = started.get(i);
            if (listener.isActive()) {
                started.set(kept++, listener);
            }
        }
        started.size(kept);
        if (kept == 0) {
            listeners.remove(player);
        }
    }

    // One player's started tasks. Completing a quest stops and starts tasks while the event that completed it
    // is still being handled, so the list is compacted only once no event is iterating it.
    private static final class Started<E> extends ObjectArrayList<TaskListener<E>> {
        private int firing;
    }
}
