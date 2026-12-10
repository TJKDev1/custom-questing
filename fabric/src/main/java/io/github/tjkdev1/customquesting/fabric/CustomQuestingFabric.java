package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.admin.QuestAdminCommand;
import io.github.tjkdev1.customquesting.importer.ImportCommand;
import io.github.tjkdev1.customquesting.network.BookSync;
import io.github.tjkdev1.customquesting.pack.PackEditor;
import io.github.tjkdev1.customquesting.pack.PackWatcher;
import io.github.tjkdev1.customquesting.pack.QuestLoader;
import io.github.tjkdev1.customquesting.pack.QuestReloadCommand;
import io.github.tjkdev1.customquesting.progress.CompletionNotices;
import io.github.tjkdev1.customquesting.progress.ProgressSync;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.progress.RewardClaims;
import io.github.tjkdev1.customquesting.task.Submissions;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;

public final class CustomQuestingFabric implements ModInitializer {
    // One per game: every data pack load and every quest-only reload goes through it.
    public static final QuestLoader QUEST_LOADER = new QuestLoader(
            FabricLoader.getInstance().getConfigDir(), CustomQuesting.taskTypes(), CustomQuesting.rewardTypes());

    @Override
    public void onInitialize() {
        CustomQuesting.init(QUEST_LOADER);
        FabricPlatform.registerProtocolCheck();
        // Fabric API registers only listeners with an id. QuestLoader is in common, which can't import Fabric API.
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "quest_files");
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(id, registries -> {
            PreparableReloadListener listener = QUEST_LOADER.listener(registries);
            return new IdentifiableResourceReloadListener() {
                @Override
                public ResourceLocation getFabricId() {
                    return id;
                }

                @Override
                public CompletableFuture<Void> reload(
                        PreparationBarrier barrier,
                        ResourceManager resources,
                        ProfilerFiller prepareProfiler,
                        ProfilerFiller applyProfiler,
                        Executor prepareExecutor,
                        Executor applyExecutor) {
                    return listener.reload(
                            barrier, resources, prepareProfiler, applyProfiler, prepareExecutor, applyExecutor);
                }
            };
        });
        PackEditor.register(QUEST_LOADER);
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> {
            QuestReloadCommand.register(dispatcher, QUEST_LOADER);
            QuestAdminCommand.register(dispatcher, QUEST_LOADER::index);
            ImportCommand.register(dispatcher, FabricLoader.getInstance().getConfigDir());
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> PackWatcher.serverStarted(server, QUEST_LOADER));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> PackWatcher.serverStopping());
        ServerLifecycleEvents.SERVER_STARTED.register(server -> QuestStates.of(server, QUEST_LOADER.index()));
        // QuestStates.of migrates progress to the reloaded book and restarts the online players' tasks from it.
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register(
                (server, resources, success) -> QuestStates.of(server, QUEST_LOADER.index()));
        BookSync.register(QUEST_LOADER::sync);
        ServerLifecycleEvents.SYNC_DATA_PACK_CONTENTS.register(
                (player, joined) -> QUEST_LOADER.sync().sendManifest(player));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            UUID player = handler.getPlayer().getUUID();
            UUID team = TeamChanges.of(server).loggedIn(player);
            QuestStates.of(server, QUEST_LOADER.index()).loggedIn(team, player);
            new RewardClaims(server, QUEST_LOADER::index).claimAuto(handler.getPlayer());
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            QuestStates.loggedOut(server, handler.getPlayer().getUUID());
            QUEST_LOADER.sync().loggedOut(handler.getPlayer().getUUID());
            ProgressSync.loggedOut(handler.getPlayer().getUUID());
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                new RewardClaims(newPlayer.server, QUEST_LOADER::index).claimAuto(newPlayer));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            RewardClaims.serverStarted(server, QUEST_LOADER::index);
            ProgressSync.serverStarted(server, QUEST_LOADER::index);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            RewardClaims.serverStopped();
            ProgressSync.serverStopped();
        });
        ServerTickEvents.END_SERVER_TICK.register(ProgressSync::tick);
        ServerLifecycleEvents.SERVER_STARTED.register(
                server -> CompletionNotices.serverStarted(server, QUEST_LOADER::index));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> CompletionNotices.serverStopped());
        ServerTickEvents.END_SERVER_TICK.register(Submissions::tick);
    }
}
