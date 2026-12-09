package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.pack.QuestLoader;
import io.github.tjkdev1.customquesting.pack.QuestReloadCommand;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;

public final class CustomQuestingFabric implements ModInitializer {
    // One per game: every data pack load and every quest-only reload goes through it.
    // No task or reward type is registered yet, so every task and reward is skipped as unknown_type.
    public static final QuestLoader QUEST_LOADER =
            new QuestLoader(FabricLoader.getInstance().getConfigDir(), new TypeRegistry<>(), new TypeRegistry<>());

    @Override
    public void onInitialize() {
        CustomQuesting.init();
        FabricPlatform.registerProtocolCheck();
        // Fabric API registers only listeners with an id. QuestLoader is in common, which can't import Fabric API.
        ResourceManagerHelper.get(PackType.SERVER_DATA)
                .registerReloadListener(new IdentifiableResourceReloadListener() {
                    @Override
                    public ResourceLocation getFabricId() {
                        return ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "quest_files");
                    }

                    @Override
                    public CompletableFuture<Void> reload(
                            PreparationBarrier barrier,
                            ResourceManager resources,
                            ProfilerFiller prepareProfiler,
                            ProfilerFiller applyProfiler,
                            Executor prepareExecutor,
                            Executor applyExecutor) {
                        return QUEST_LOADER.reload(
                                barrier, resources, prepareProfiler, applyProfiler, prepareExecutor, applyExecutor);
                    }
                });
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, context, selection) -> QuestReloadCommand.register(dispatcher, QUEST_LOADER));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            UUID team = TeamChanges.of(server).loggedIn(handler.getPlayer().getUUID());
            QuestStates.of(server, QUEST_LOADER.index()).loggedIn(team);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                QuestStates.loggedOut(server, handler.getPlayer().getUUID()));
    }
}
