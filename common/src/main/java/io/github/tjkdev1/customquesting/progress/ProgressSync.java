package io.github.tjkdev1.customquesting.progress;

import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.network.OpenChapter;
import io.github.tjkdev1.customquesting.network.ProgressUpdate;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.Visibility;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

// Sends each player who has opened the book the progress of the chapter they have open, and the changes to their
// team's frontier in every chapter. Quest events are queued per team and sent at the end of the tick, one update per
// player. A new book, a team change, a team merge and a reset send the whole chapter and frontier again. See
// docs/DESIGN.md#sync.
public final class ProgressSync implements QuestEvents.Listener {
    // A custom payload holds at most 1 MiB. An update that doesn't fit is split.
    static final int MAX_BYTES = 1024 * 1024 - 1024;
    // Ticks between two chapters a client opens, so that it can't make the server send a chapter's progress every
    // tick. A later request waits for the interval instead of being dropped. Closing the book sends nothing, so it
    // doesn't wait.
    static final int OPEN_INTERVAL = 4;

    // The running server's sync. Read and written on the server thread only.
    private static @Nullable ProgressSync running;

    private final ProgressStore store;
    private final Supplier<QuestIndex> index;
    private final BiConsumer<UUID, ProgressUpdate> send;
    private final Object2ObjectOpenHashMap<UUID, Viewer> byPlayer = new Object2ObjectOpenHashMap<>();
    // The same viewers, in a list, so that the tick loops over them without an iterator.
    private final ArrayList<Viewer> viewers = new ArrayList<>();
    // Only teams with a viewer have an entry, so events for other teams cost a lookup.
    private final Object2ObjectOpenHashMap<UUID, Changes> byTeam = new Object2ObjectOpenHashMap<>();
    private @Nullable QuestIndex statesIndex;
    private @Nullable QuestStates states;

    ProgressSync(ProgressStore store, Supplier<QuestIndex> index, BiConsumer<UUID, ProgressUpdate> send) {
        this.store = store;
        this.index = index;
        this.send = send;
    }

    public ProgressSync(MinecraftServer server, Supplier<QuestIndex> index) {
        this(ProgressStore.get(server), index, (player, update) -> {
            ServerPlayer online = server.getPlayerList().getPlayer(player);
            if (online != null) {
                Platform.CURRENT.send(online, update);
            }
        });
    }

    public static void serverStarted(MinecraftServer server, Supplier<QuestIndex> index) {
        running = new ProgressSync(server, index);
        QuestEvents.INSTANCE.subscribe(running);
    }

    public static void serverStopped() {
        if (running != null) {
            QuestEvents.INSTANCE.unsubscribe(running);
            running = null;
        }
    }

    // Each loader calls it at the end of every server tick.
    public static void tick(MinecraftServer server) {
        if (running != null) {
            running.flush(server.getTickCount());
        }
    }

    public static void loggedOut(UUID player) {
        if (running != null) {
            running.forget(player);
        }
    }

    public static void opened(OpenChapter payload, ServerPlayer player) {
        if (running != null) {
            running.open(player.getUUID(), payload.chapter());
        }
    }

    // A chapter the book doesn't have is answered with no quests, as an empty chapter is. Every team sees every
    // chapter until chapter unlock conditions arrive.
    // TODO(#227): ignore a chapter whose unlock condition the player's team hasn't met.
    @HotPath
    public void open(UUID player, @Nullable ResourceLocation chapter) {
        Viewer viewer = byPlayer.get(player);
        if (viewer == null) {
            viewer = new Viewer(player);
            byPlayer.put(player, viewer);
            viewers.add(viewer);
        }
        viewer.requested = chapter;
        viewer.opening = true;
    }

    public void forget(UUID player) {
        Viewer viewer = byPlayer.remove(player);
        if (viewer != null) {
            viewers.remove(viewer);
            release(viewer.team);
        }
    }

    @Override
    @HotPath
    public void taskProgressed(UUID team, UUID player, ResourceLocation quest, String task, long count) {
        changed(team, quest, false);
    }

    @Override
    @HotPath
    public void completed(UUID team, @Nullable UUID player, ResourceLocation quest) {
        changed(team, quest, true);
    }

    @Override
    public void reset(UUID team, ResourceLocation quest) {
        Changes changes = byTeam.get(team);
        if (changes != null) {
            changes.reset = true;
        }
    }

    @Override
    @HotPath
    public void claimed(UUID player, RewardKey reward) {
        Viewer viewer = byPlayer.get(player);
        int quest = indexOf(reward.quest());
        if (viewer != null && quest >= 0) {
            viewer.claimed.add(quest);
        }
    }

    @HotPath
    public void flush(int tick) {
        QuestIndex current = index.get();
        if (current != statesIndex) {
            states = QuestStates.of(store, current);
            statesIndex = current;
        }
        for (int i = 0; i < viewers.size(); i++) {
            flush(viewers.get(i), current, tick);
        }
        for (int i = 0; i < viewers.size(); i++) {
            Changes changes = viewers.get(i).changes;
            if (changes != null) {
                changes.clear();
            }
        }
    }

    @HotPath
    private void flush(Viewer viewer, QuestIndex current, int tick) {
        boolean opened = viewer.opening && (viewer.requested == null || tick >= viewer.nextOpen);
        if (opened) {
            viewer.opening = false;
            viewer.chapter = viewer.requested;
            if (viewer.chapter != null) {
                viewer.nextOpen = tick + OPEN_INTERVAL;
            }
        }
        UUID team = store.teamOf(viewer.player);
        Changes changes = viewer.changes;
        if (changes == null
                || viewer.index != current
                || !team.equals(viewer.team)
                || store.team(team).frontier != viewer.frontier
                || changes.reset) {
            bind(viewer, current, team);
            update(viewer, current, true, true);
        } else if (opened && viewer.chapter != null) {
            update(viewer, current, true, false);
        } else if (!changes.quests.isEmpty() || !viewer.claimed.isEmpty()) {
            update(viewer, current, false, false);
        }
        viewer.claimed.clear();
    }

    // Brings the viewer up to date with the index, their team and its frontier, which the update after this sends in
    // full.
    private void bind(Viewer viewer, QuestIndex current, UUID team) {
        if (!team.equals(viewer.team)) {
            UUID previous = viewer.team;
            viewer.team = team;
            release(previous);
            viewer.changes = byTeam.computeIfAbsent(team, unused -> new Changes());
        }
        viewer.index = current;
        states().frontier(team);
        viewer.frontier = store.team(team).frontier;
    }

    // Drops the team's queue once no viewer is in the team.
    private void release(@Nullable UUID team) {
        if (team == null) {
            return;
        }
        for (int i = 0; i < viewers.size(); i++) {
            if (team.equals(viewers.get(i).team)) {
                return;
            }
        }
        byTeam.remove(team);
    }

    @HotPath
    private void changed(UUID team, ResourceLocation id, boolean completed) {
        Changes changes = byTeam.get(team);
        int quest = indexOf(id);
        if (changes != null && quest >= 0) {
            changes.quests.add(quest);
            if (completed) {
                changes.completed.add(quest);
            }
        }
    }

    // -1 for a quest of an index the viewers haven't been sent yet. The next flush sends them everything.
    @HotPath
    private int indexOf(ResourceLocation quest) {
        QuestIndex current = index.get();
        return current == statesIndex ? current.indexOf(quest) : -1;
    }

    private QuestStates states() {
        if (states == null) {
            throw new IllegalStateException("ProgressSync sent an update before its first flush");
        }
        return states;
    }

    private void update(Viewer viewer, QuestIndex current, boolean chapterReplaced, boolean frontierReplaced) {
        UUID team = viewer.team;
        Changes changes = viewer.changes;
        QuestStates.Frontier frontier = viewer.frontier;
        if (team == null || changes == null || frontier == null) {
            throw new IllegalStateException("Player " + viewer.player + " was sent progress before their team's");
        }
        ResourceLocation chapter = viewer.chapter;
        Update update = new Update(viewer.player, chapterReplaced ? chapter : null, frontierReplaced);
        // Quests a completion makes available may be hidden ones that kept task counts while the team couldn't see
        // them, so the delta sends their progress too.
        IntOpenHashSet quests = new IntOpenHashSet();
        if (frontierReplaced) {
            for (IntIterator it = frontier.quests.iterator(); it.hasNext(); ) {
                addToFrontier(update, current, it.nextInt());
            }
        } else {
            quests.addAll(changes.quests);
            quests.addAll(viewer.claimed);
            for (IntIterator it = changes.completed.iterator(); it.hasNext(); ) {
                int quest = it.nextInt();
                update.removeFromFrontier(current.id(quest));
                IntList dependents = current.dependents(quest);
                for (int i = 0; i < dependents.size(); i++) {
                    if (frontier.quests.contains(dependents.getInt(i))) {
                        addToFrontier(update, current, dependents.getInt(i));
                        quests.add(dependents.getInt(i));
                    }
                }
            }
        }
        if (chapter != null) {
            if (chapterReplaced) {
                IntList members = current.questsIn(chapter);
                for (int i = 0; i < members.size(); i++) {
                    addQuest(update, viewer.player, team, current, members.getInt(i));
                }
            } else {
                for (IntIterator it = quests.iterator(); it.hasNext(); ) {
                    int quest = it.nextInt();
                    if (QuestIndex.chapterOf(current.id(quest)).equals(chapter)) {
                        addQuest(update, viewer.player, team, current, quest);
                    }
                }
            }
        }
        update.finish();
    }

    // A secret quest on the frontier isn't complete, so the player can't see it.
    private static void addToFrontier(Update update, QuestIndex current, int quest) {
        if (current.quest(quest).visibility() != Visibility.SECRET) {
            update.addToFrontier(current.id(quest));
        }
    }

    // Leaves out a quest the player can't see or has no progress in, and a task or reward whose id a payload can't
    // hold.
    private void addQuest(Update update, UUID player, UUID team, QuestIndex current, int quest) {
        if (!states().isVisible(team, quest)) {
            return;
        }
        ResourceLocation id = current.id(quest);
        Quest definition = current.quest(quest);
        TeamProgress progress = store.team(team);
        List<ProgressUpdate.TaskCount> tasks = new ArrayList<>();
        for (Entry<?> task : definition.tasks()) {
            long count = progress.count(id, task.id());
            if (count > 0 && task.id().length() <= ProgressUpdate.MAX_ID_LENGTH) {
                tasks.add(new ProgressUpdate.TaskCount(task.id(), count));
            }
        }
        PlayerClaims claims = store.claims(player);
        List<String> claimed = new ArrayList<>();
        for (Entry<?> reward : definition.rewards()) {
            if (reward.id().length() <= ProgressUpdate.MAX_ID_LENGTH
                    && claims.isClaimed(new RewardKey(id, reward.id()))) {
                claimed.add(reward.id());
            }
        }
        boolean complete = progress.isComplete(id);
        if (complete || !tasks.isEmpty() || !claimed.isEmpty()) {
            update.addQuest(new ProgressUpdate.QuestProgress(id, complete, tasks, claimed));
        }
    }

    // Upper bounds of the encoded size: a VarInt length and up to 3 bytes per character. Ids hold only ASCII
    // characters, which take 1 byte each.
    static int bytes(String text) {
        return 5 + 3 * text.length();
    }

    static int bytes(ResourceLocation id) {
        return 5 + id.getNamespace().length() + 1 + id.getPath().length();
    }

    // The update without entries: the chapter, frontierReplaced and three list lengths.
    static int header(@Nullable ResourceLocation chapter) {
        return 1 + (chapter == null ? 0 : bytes(chapter)) + 1 + 3 * 5;
    }

    static int bytes(ProgressUpdate.QuestProgress quest) {
        int bytes = bytes(quest.quest()) + 1 + 5 + 5;
        for (ProgressUpdate.TaskCount task : quest.tasks()) {
            bytes += bytes(task.task()) + 10;
        }
        for (String reward : quest.claimed()) {
            bytes += bytes(reward);
        }
        return bytes;
    }

    // One update for one player, split into payloads that each fit MAX_BYTES. Only the first carries the chapter and
    // frontierReplaced. An entry larger than a payload, such as a quest with tens of thousands of tasks, is left out.
    private final class Update {
        private final UUID player;
        private @Nullable ResourceLocation chapter;
        private boolean frontierReplaced;
        private List<ProgressUpdate.QuestProgress> quests = new ArrayList<>();
        private List<ResourceLocation> added = new ArrayList<>();
        private List<ResourceLocation> removed = new ArrayList<>();
        private int bytes;

        Update(UUID player, @Nullable ResourceLocation chapter, boolean frontierReplaced) {
            this.player = player;
            this.chapter = chapter;
            this.frontierReplaced = frontierReplaced;
            this.bytes = header(chapter);
        }

        void addQuest(ProgressUpdate.QuestProgress quest) {
            if (makeRoom(bytes(quest))) {
                quests.add(quest);
            }
        }

        void addToFrontier(ResourceLocation quest) {
            if (makeRoom(bytes(quest))) {
                added.add(quest);
            }
        }

        void removeFromFrontier(ResourceLocation quest) {
            if (makeRoom(bytes(quest))) {
                removed.add(quest);
            }
        }

        private boolean makeRoom(int entry) {
            if (entry > MAX_BYTES - header(chapter)) {
                return false;
            }
            if (bytes + entry > MAX_BYTES) {
                sendPart();
            }
            bytes += entry;
            return true;
        }

        void finish() {
            if (chapter != null || frontierReplaced || !quests.isEmpty() || !added.isEmpty() || !removed.isEmpty()) {
                sendPart();
            }
        }

        private void sendPart() {
            send.accept(player, new ProgressUpdate(chapter, frontierReplaced, quests, added, removed));
            chapter = null;
            frontierReplaced = false;
            quests = new ArrayList<>();
            added = new ArrayList<>();
            removed = new ArrayList<>();
            bytes = header(chapter);
        }
    }

    private static final class Viewer {
        final UUID player;
        // The chapter the client last asked for, and whether the server has yet to answer.
        @Nullable
        ResourceLocation requested;

        boolean opening;
        int nextOpen;

        @Nullable
        ResourceLocation chapter;
        // As of the last update with the whole frontier. Null until the first.
        @Nullable
        UUID team;

        @Nullable
        Changes changes;

        @Nullable
        QuestIndex index;

        QuestStates.@Nullable Frontier frontier;
        // Quests whose rewards the player claimed since the last tick.
        final IntOpenHashSet claimed = new IntOpenHashSet();

        Viewer(UUID player) {
            this.player = player;
        }
    }

    // A team's quest events since the last tick.
    private static final class Changes {
        final IntOpenHashSet quests = new IntOpenHashSet();
        final IntOpenHashSet completed = new IntOpenHashSet();
        boolean reset;

        void clear() {
            quests.clear();
            completed.clear();
            reset = false;
        }
    }
}
