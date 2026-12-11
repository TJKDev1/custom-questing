package io.github.tjkdev1.customquesting.progress;

import io.github.tjkdev1.customquesting.network.QuestCompleted;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.quest.Claim;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.reward.ChoiceReward;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

// Tells each online member of a team that it completed a quest, so their client shows a toast and plays a sound. See
// docs/DESIGN.md#sounds-and-toasts.
public final class CompletionNotices implements QuestEvents.Listener {
    // The running server's listener. Read and written on the server thread only.
    private static @Nullable CompletionNotices running;

    private final MinecraftServer server;
    private final Supplier<QuestIndex> index;
    private final ProgressStore store;
    private final BiConsumer<ServerPlayer, QuestCompleted> send;

    public CompletionNotices(
            MinecraftServer server, Supplier<QuestIndex> index, BiConsumer<ServerPlayer, QuestCompleted> send) {
        this.server = server;
        this.index = index;
        this.store = ProgressStore.get(server);
        this.send = send;
    }

    public static void serverStarted(MinecraftServer server, Supplier<QuestIndex> index) {
        running = new CompletionNotices(server, index, Platform.CURRENT::send);
        QuestEvents.INSTANCE.subscribe(running);
    }

    public static void serverStopped() {
        if (running != null) {
            QuestEvents.INSTANCE.unsubscribe(running);
            running = null;
        }
    }

    @Override
    public void completed(UUID team, @Nullable UUID completer, ResourceLocation id) {
        QuestCompleted notice = notice(index.get(), id);
        if (notice == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (QuestStates.teamOf(store, player.getUUID()).equals(team)) {
                send.accept(player, notice);
            }
        }
    }

    // An auto quest's choice rewards wait for the player's picks, so they're ready to claim too. Null for a quest
    // missing from the index: it was completed through another index, as GameTests do with their own
    // books.
    static @Nullable QuestCompleted notice(QuestIndex quests, ResourceLocation id) {
        int quest = quests.indexOf(id);
        if (quest < 0) {
            return null;
        }
        Quest definition = quests.quest(quest);
        return new QuestCompleted(
                id,
                definition.title().toComponent(),
                quests.claim(quest) == Claim.MANUAL
                        ? !definition.rewards().isEmpty()
                        : definition.rewards().stream().anyMatch(reward -> reward.value() instanceof ChoiceReward),
                quests.book(quest).theme());
    }
}
