package io.github.tjkdev1.customquesting.task;

import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;

// Submission tasks: the ones without consume started for each player, which are checked after the player's stores
// change, and hand-ins from the client. Runs on the server thread only.
public final class Submissions {
    private static final EventSource<ServerPlayer> HELD = new EventSource<>(player -> {
        throw new IllegalStateException("Submission tasks never count distinct keys");
    });
    // The players marked in this tick, once each, and the list the last tick's marks were checked from. tick swaps
    // the two, so that it allocates nothing.
    private static final ObjectOpenHashSet<UUID> MARKED = new ObjectOpenHashSet<>();
    private static ObjectArrayList<UUID> changed = new ObjectArrayList<>();
    private static ObjectArrayList<UUID> checking = new ObjectArrayList<>();

    private Submissions() {}

    static void start(UUID player, HeldListener<?> listener) {
        HELD.start(player, listener);
        mark(player);
    }

    static void stop(UUID player, QuestStates.Frontier frontier, int quest) {
        HELD.stop(player, frontier, quest);
    }

    // Runs for every change to any player's inventory or levels, so it only marks the player for the end of the tick.
    @HotPath
    public static void changed(UUID player) {
        if (HELD.isStarted(player)) {
            mark(player);
        }
    }

    @HotPath
    private static void mark(UUID player) {
        if (MARKED.add(player)) {
            changed.add(player);
        }
    }

    // A marked player's tasks are checked once, however many slots changed in the tick. Tasks that a check starts, by
    // completing a quest, are checked at the end of the next tick. A benchmark can't build a server, so
    // SubmissionBenchmark measures drain and tick(UUID, ServerPlayer), which do the work.
    @HotPath
    public static void tick(MinecraftServer server) {
        PlayerList list = server.getPlayerList();
        ObjectArrayList<UUID> players = drain();
        for (int i = 0; i < players.size(); i++) {
            UUID id = players.get(i);
            ServerPlayer player = list.getPlayer(id);
            // A spectator's tasks wait, as for every task, and are checked at the end of the tick in which the player
            // leaves spectator mode, which changes neither the inventory nor the levels.
            if (player != null && player.isSpectator()) {
                mark(id);
            } else if (player != null) {
                tick(id, player);
            }
        }
    }

    // The player list holds no fake players.
    @HotPath
    static void tick(UUID id, ServerPlayer player) {
        HELD.fire(id, false, player);
    }

    @HotPath
    static ObjectArrayList<UUID> drain() {
        ObjectArrayList<UUID> players = changed;
        checking.clear();
        changed = checking;
        checking = players;
        MARKED.clear();
        return players;
    }

    // The client is untrusted: the quest has to be on the team's frontier and visible to the player, and the task one
    // the player hands in. Spectators are ignored, as they are for every task, and so is a dead player, whose levels
    // and items are about to go.
    public static void handIn(
            ServerPlayer player, QuestIndex index, QuestStates states, ResourceLocation id, String task) {
        int quest = index.indexOf(id);
        if (quest < 0 || player.isSpectator() || !player.isAlive()) {
            return;
        }
        UUID team = states.team(player.getUUID());
        if (!states.frontier(team).contains(quest) || !states.isVisible(team, quest)) {
            return;
        }
        for (Entry<?> entry : index.quest(quest).tasks()) {
            if (entry.id().equals(task)) {
                handIn(player, states, team, quest, entry);
                return;
            }
        }
    }

    private static <T> void handIn(ServerPlayer player, QuestStates states, UUID team, int quest, Entry<T> task) {
        switch (task.type()) {
            case TaskType<T> type -> type.shape().handIn(player, states, team, quest, task);
            case RewardType<T> type ->
                throw new IllegalStateException("Reward type " + type.id() + " in the tasks of a quest; Quest.codec"
                        + " decodes tasks with the task types only");
        }
    }
}
