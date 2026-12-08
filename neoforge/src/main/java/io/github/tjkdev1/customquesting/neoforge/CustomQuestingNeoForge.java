package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.pack.QuestLoader;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import io.github.tjkdev1.customquesting.pack.QuestReloadCommand;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;

@Mod(CustomQuesting.MOD_ID)
public final class CustomQuestingNeoForge {
    // One per game: every data pack load and every quest-only reload goes through it.
    // No task or reward type is registered yet, so every task and reward is skipped as unknown_type.
    public static final QuestLoader QUEST_LOADER =
            new QuestLoader(FMLPaths.CONFIGDIR.get(), new TypeRegistry<>(), new TypeRegistry<>());

    public CustomQuestingNeoForge(IEventBus modBus) {
        CustomQuesting.init();
        // Fires for the server's data packs and the client's resource packs; the same folder serves both. The trusted
        // repository holds the vanilla data a client decodes a server's known packs with, so the client's own folder
        // stays out of it.
        modBus.addListener(AddPackFindersEvent.class, event -> {
            if (!event.isTrusted()) {
                event.addRepositorySource(new QuestPackSource(FMLPaths.CONFIGDIR.get()));
            }
        });
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, event -> event.addListener(QUEST_LOADER));
        NeoForge.EVENT_BUS.addListener(
                RegisterCommandsEvent.class, event -> QuestReloadCommand.register(event.getDispatcher(), QUEST_LOADER));
        NeoForge.EVENT_BUS.addListener(PermissionGatherEvent.Nodes.class, NeoForgePlatform::registerNodes);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                TeamChanges.of(player.server).loggedIn(player.getUUID());
            }
        });
        modBus.addListener(RegisterPayloadHandlersEvent.class, NeoForgePlatform::registerPayloads);
        modBus.addListener(RegisterConfigurationTasksEvent.class, NeoForgePlatform::registerConfigurationTasks);
    }
}
