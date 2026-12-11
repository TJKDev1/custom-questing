package io.github.tjkdev1.customquesting.compat.kubejs;

import dev.latvian.mods.kubejs.event.EventHandler;
import dev.latvian.mods.kubejs.script.ScriptType;
import io.github.tjkdev1.customquesting.compat.Integration;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestEvents;
import io.github.tjkdev1.customquesting.progress.RewardKey;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jspecify.annotations.Nullable;

// Posts each quest event to server scripts through the handlers in KubeJsPlugin. QuestStates calls these per task
// progress, yet they aren't @HotPath: HotPathCheck wants a benchmark in common, which can't load KubeJS. With no script
// listening, each is a field read and a null check and allocates nothing. A listening script gets an event object and
// runs in Rhino, which the pack author chose.
public final class KubeJsIntegration implements Integration, QuestEvents.Listener {
    @Override
    public void register() {
        QuestEvents.INSTANCE.subscribe(this);
    }

    @Override
    public void started(UUID team, UUID player, ResourceLocation quest) {
        MinecraftServer server = listenedServer(KubeJsPlugin.STARTED);
        if (server != null) {
            KubeJsPlugin.STARTED.post(ScriptType.SERVER, new QuestKubeEvent(server, team, player, quest));
        }
    }

    @Override
    public void taskProgressed(UUID team, UUID player, ResourceLocation quest, String task, long count) {
        MinecraftServer server = listenedServer(KubeJsPlugin.PROGRESS);
        if (server != null) {
            KubeJsPlugin.PROGRESS.post(ScriptType.SERVER, new TaskKubeEvent(server, team, player, quest, task, count));
        }
    }

    @Override
    public void completed(UUID team, @Nullable UUID player, ResourceLocation quest) {
        MinecraftServer server = listenedServer(KubeJsPlugin.COMPLETED);
        if (server != null) {
            KubeJsPlugin.COMPLETED.post(ScriptType.SERVER, new QuestKubeEvent(server, team, player, quest));
        }
    }

    @Override
    public void claimed(UUID player, RewardKey reward) {
        MinecraftServer server = listenedServer(KubeJsPlugin.CLAIMED);
        if (server != null) {
            UUID team = ProgressStore.get(server).lastTeam(player).orElse(player);
            KubeJsPlugin.CLAIMED.post(
                    ScriptType.SERVER, new ClaimKubeEvent(server, team, player, reward.quest(), reward.reward()));
        }
    }

    @Override
    public void reset(UUID team, ResourceLocation quest) {
        MinecraftServer server = listenedServer(KubeJsPlugin.RESET);
        if (server != null) {
            KubeJsPlugin.RESET.post(ScriptType.SERVER, new QuestKubeEvent(server, team, null, quest));
        }
    }

    // Null when no script listens. Quest events fire on the server thread, while a server runs.
    private static @Nullable MinecraftServer listenedServer(EventHandler handler) {
        return handler.hasListeners() ? ServerLifecycleHooks.getCurrentServer() : null;
    }
}
