package io.github.tjkdev1.customquesting.neoforge.client;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.client.QuestToasts;
import io.github.tjkdev1.customquesting.client.UiTestKey;
import io.github.tjkdev1.customquesting.client.book.QuestBookScreen;
import io.github.tjkdev1.customquesting.client.editor.EditorExportCommand;
import io.github.tjkdev1.customquesting.client.editor.ItemAtlasExport;
import io.github.tjkdev1.customquesting.client.livesync.EditorCommand;
import io.github.tjkdev1.customquesting.client.sync.SyncedBook;
import io.github.tjkdev1.customquesting.client.theme.ThemeLoader;
import io.github.tjkdev1.customquesting.neoforge.NeoForgePlatform;
import io.github.tjkdev1.customquesting.network.ChapterManifest;
import io.github.tjkdev1.customquesting.network.ProgressUpdate;
import io.github.tjkdev1.customquesting.network.PublicChapter;
import io.github.tjkdev1.customquesting.network.QuestCompleted;
import io.github.tjkdev1.customquesting.platform.client.ClientPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = CustomQuesting.MOD_ID, dist = Dist.CLIENT)
public final class CustomQuestingNeoForgeClient {
    public CustomQuestingNeoForgeClient(IEventBus modBus) {
        // No client screen reads FileEditResult yet, so the handler ignores it.
        NeoForgePlatform.setClientHandler(payload -> {
            if (payload instanceof QuestCompleted completed) {
                QuestToasts.show(completed);
            } else if (payload instanceof ChapterManifest
                    || payload instanceof PublicChapter
                    || payload instanceof ProgressUpdate) {
                SyncedBook.handle(payload);
            }
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> SyncedBook.disconnected());
        modBus.addListener(
                RegisterClientReloadListenersEvent.class, event -> event.registerReloadListener(ThemeLoader.INSTANCE));
        NeoForge.EVENT_BUS.addListener(
                RegisterClientCommandsEvent.class,
                event -> EditorExportCommand.register(
                        event.getDispatcher(),
                        FMLPaths.CONFIGDIR.get(),
                        (source, message) -> source.sendSuccess(() -> message, false),
                        CommandSourceStack::sendFailure));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> ItemAtlasExport.tick());
        modBus.addListener(RegisterKeyMappingsEvent.class, NeoForgeClientPlatform::registerKeys);
        QuestBookScreen.register(ClientPlatform.CURRENT);
        if (!FMLEnvironment.production) {
            modBus.addListener(RegisterKeyMappingsEvent.class, event -> event.register(UiTestKey.KEY));
            NeoForge.EVENT_BUS.addListener(
                    ClientTickEvent.Post.class, event -> UiTestKey.openScreenOnPress(Minecraft.getInstance()));
            NeoForge.EVENT_BUS.addListener(
                    RegisterClientCommandsEvent.class,
                    event -> EditorDataCommand.register(event.getDispatcher(), FMLPaths.CONFIGDIR.get()));
            NeoForge.EVENT_BUS.addListener(
                    RegisterClientCommandsEvent.class,
                    event -> EditorCommand.register(
                            event.getDispatcher(), (source, message) -> source.sendSuccess(() -> message, false)));
        }
    }
}
