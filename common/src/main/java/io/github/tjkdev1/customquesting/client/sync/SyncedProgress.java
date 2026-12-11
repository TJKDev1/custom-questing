package io.github.tjkdev1.customquesting.client.sync;

import io.github.tjkdev1.customquesting.network.OpenChapter;
import io.github.tjkdev1.customquesting.network.ProgressUpdate;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.QuestState;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// The player's progress as the server sends it: the quests of the chapter the player has open, and the team's frontier
// in every chapter since the book was first opened. See docs/DESIGN.md#sync.
public final class SyncedProgress {
    private static @Nullable SyncedProgress current;

    private final Consumer<OpenChapter> send;
    private @Nullable ResourceLocation opened;
    private @Nullable ResourceLocation chapter;
    private final Map<ResourceLocation, ProgressUpdate.QuestProgress> quests = new HashMap<>();
    private final Set<ResourceLocation> frontier = new HashSet<>();
    private int changes;

    public SyncedProgress(Consumer<OpenChapter> send) {
        this.send = send;
    }

    // Empty until the server's first manifest, and again once the client leaves.
    public static Optional<SyncedProgress> current() {
        return Optional.ofNullable(current);
    }

    static void connected(Consumer<OpenChapter> send) {
        if (current == null) {
            current = new SyncedProgress(send);
        }
    }

    static void disconnected() {
        current = null;
    }

    static void handle(ProgressUpdate update) {
        if (current != null) {
            current.receive(update);
        }
    }

    // Tells the server only when the chapter differs from the last one, so the screen can call it every frame. The
    // chapter's progress arrives later; until then chapter() names another chapter or none.
    public void open(ResourceLocation chapter) {
        if (!chapter.equals(opened)) {
            opened = chapter;
            send.accept(new OpenChapter(chapter));
        }
    }

    public void close() {
        if (opened != null) {
            opened = null;
            chapter = null;
            quests.clear();
            changes++;
            send.accept(new OpenChapter(null));
        }
    }

    // Goes up with every update and every close, so a screen can tell when to read states again.
    public int changes() {
        return changes;
    }

    // The chapter whose progress the client holds.
    public Optional<ResourceLocation> chapter() {
        return Optional.ofNullable(chapter);
    }

    // quest is the definition the client has for id.
    public QuestState state(ResourceLocation id, Quest quest) {
        ProgressUpdate.QuestProgress progress = progress(id);
        if (progress != null && progress.complete()) {
            for (Entry<?> reward : quest.rewards()) {
                if (!progress.claimed().contains(reward.id())) {
                    return QuestState.UNCLAIMED;
                }
            }
            return QuestState.COMPLETE;
        }
        if (!frontier.contains(id)) {
            return QuestState.LOCKED;
        }
        return progress == null || progress.tasks().isEmpty() ? QuestState.AVAILABLE : QuestState.IN_PROGRESS;
    }

    public long count(ResourceLocation quest, String task) {
        ProgressUpdate.QuestProgress progress = progress(quest);
        if (progress != null) {
            for (ProgressUpdate.TaskCount count : progress.tasks()) {
                if (count.task().equals(task)) {
                    return count.count();
                }
            }
        }
        return 0;
    }

    // Available and incomplete, in any chapter.
    public boolean isOnFrontier(ResourceLocation quest) {
        return frontier.contains(quest);
    }

    private ProgressUpdate.@Nullable QuestProgress progress(ResourceLocation quest) {
        if (!Objects.equals(QuestIndex.chapterOf(quest), chapter)) {
            throw new IllegalArgumentException(
                    "Quest " + quest + " isn't in chapter " + chapter + ", whose progress the client holds");
        }
        return quests.get(quest);
    }

    // An update sent before the server heard that the book closed keeps only its frontier changes. The next open gets
    // the chapter again.
    void receive(ProgressUpdate update) {
        changes++;
        if (update.frontierReplaced()) {
            frontier.clear();
        }
        if (opened != null) {
            if (update.chapter() != null) {
                chapter = update.chapter();
                quests.clear();
            }
            for (ProgressUpdate.QuestProgress quest : update.quests()) {
                quests.put(quest.quest(), quest);
            }
        }
        frontier.addAll(update.frontierAdded());
        frontier.removeAll(update.frontierRemoved());
    }
}
