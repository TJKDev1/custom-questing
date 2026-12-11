package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.admin.QuestAdminCommand;
import io.github.tjkdev1.customquesting.importer.ImportCommand;
import io.github.tjkdev1.customquesting.network.BookSync;
import io.github.tjkdev1.customquesting.pack.PackEditor;
import io.github.tjkdev1.customquesting.pack.PackWatcher;
import io.github.tjkdev1.customquesting.pack.QuestLoader;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import io.github.tjkdev1.customquesting.pack.QuestReloadCommand;
import io.github.tjkdev1.customquesting.progress.CompletionNotices;
import io.github.tjkdev1.customquesting.progress.ProgressSync;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.progress.RewardClaims;
import io.github.tjkdev1.customquesting.task.Submissions;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;

@Mod(CustomQuesting.MOD_ID)
public final class CustomQuestingNeoForge {
    // One per game: every data pack load and every quest-only reload goes through it.
    public static final QuestLoader QUEST_LOADER =
            new QuestLoader(FMLPaths.CONFIGDIR.get(), CustomQuesting.taskTypes(), CustomQuesting.rewardTypes());

    public CustomQuestingNeoForge(IEventBus modBus) {
        CustomQuesting.init(QUEST_LOADER);
        // Fires for the server's data packs and the client's resource packs; the same folder serves both. The trusted
        // repository holds the vanilla data a client decodes a server's known packs with, so the client's own folder
        // stays out of it.
        modBus.addListener(AddPackFindersEvent.class, event -> {
            if (!event.isTrusted()) {
                event.addRepositorySource(new QuestPackSource(FMLPaths.CONFIGDIR.get()));
            }
        });
        PackEditor.register(QUEST_LOADER);
        // getRegistryAccess() can't create the tags a file names before they're loaded, as this lookup can.
        NeoForge.EVENT_BUS.addListener(
                AddReloadListenerEvent.class,
                event -> event.addListener(
                        QUEST_LOADER.listener(event.getServerResources().getRegistryLookup())));
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> {
            QuestReloadCommand.register(event.getDispatcher(), QUEST_LOADER);
            QuestAdminCommand.register(event.getDispatcher(), QUEST_LOADER::index);
            ImportCommand.register(event.getDispatcher(), FMLPaths.CONFIGDIR.get());
        });
        NeoForge.EVENT_BUS.addListener(PermissionGatherEvent.Nodes.class, NeoForgePlatform::registerNodes);
        NeoForge.EVENT_BUS.addListener(
                ServerStartedEvent.class, event -> PackWatcher.serverStarted(event.getServer(), QUEST_LOADER));
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> PackWatcher.serverStopping());
        NeoForge.EVENT_BUS.addListener(
                ServerStartedEvent.class, event -> QuestStates.of(event.getServer(), QUEST_LOADER.index()));
        // PlayerList.reloadResources fires it with no player at the end of /reload, on the server thread.
        // QuestStates.of
        // migrates progress to the reloaded book and restarts the online players' tasks from it.
        NeoForge.EVENT_BUS.addListener(OnDatapackSyncEvent.class, event -> {
            if (event.getPlayer() == null) {
                QuestStates.of(event.getPlayerList().getServer(), QUEST_LOADER.index());
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                UUID team = TeamChanges.of(player.server).loggedIn(player.getUUID());
                QuestStates.of(player.server, QUEST_LOADER.index()).loggedIn(team, player.getUUID());
                new RewardClaims(player.server, QUEST_LOADER::index).claimAuto(player);
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerRespawnEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                new RewardClaims(player.server, QUEST_LOADER::index).claimAuto(player);
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                QuestStates.loggedOut(player.server, player.getUUID());
                QUEST_LOADER.sync().loggedOut(player.getUUID());
                ProgressSync.loggedOut(player.getUUID());
            }
        });
        NeoForge.EVENT_BUS.addListener(
                ServerStartedEvent.class,
                event -> CompletionNotices.serverStarted(event.getServer(), QUEST_LOADER::index));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> CompletionNotices.serverStopped());
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> Submissions.tick(event.getServer()));
        modBus.addListener(RegisterEvent.class, NeoForgePlatform::registerSoundEvents);
        BookSync.register(QUEST_LOADER::sync);
        NeoForge.EVENT_BUS.addListener(
                OnDatapackSyncEvent.class,
                event -> event.getRelevantPlayers().forEach(QUEST_LOADER.sync()::sendManifest));
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> {
            RewardClaims.serverStarted(event.getServer(), QUEST_LOADER::index);
            ProgressSync.serverStarted(event.getServer(), QUEST_LOADER::index);
        });
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> {
            RewardClaims.serverStopped();
            ProgressSync.serverStopped();
        });
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> ProgressSync.tick(event.getServer()));
        modBus.addListener(RegisterEvent.class, NeoForgePlatform::registerItems);
        modBus.addListener(RegisterPayloadHandlersEvent.class, NeoForgePlatform::registerPayloads);
        modBus.addListener(RegisterConfigurationTasksEvent.class, NeoForgePlatform::registerConfigurationTasks);
    }
}
