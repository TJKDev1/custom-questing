package io.github.tjkdev1.customquesting.fabric.client;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.client.QuestToasts;
import io.github.tjkdev1.customquesting.client.UiTestKey;
import io.github.tjkdev1.customquesting.client.book.QuestBookScreen;
import io.github.tjkdev1.customquesting.client.editor.EditorExportCommand;
import io.github.tjkdev1.customquesting.client.editor.ItemAtlasExport;
import io.github.tjkdev1.customquesting.client.livesync.EditorCommand;
import io.github.tjkdev1.customquesting.client.sync.SyncedBook;
import io.github.tjkdev1.customquesting.client.theme.ThemeLoader;
import io.github.tjkdev1.customquesting.network.ChapterManifest;
import io.github.tjkdev1.customquesting.network.ProgressUpdate;
import io.github.tjkdev1.customquesting.network.ProtocolVersion;
import io.github.tjkdev1.customquesting.network.PublicChapter;
import io.github.tjkdev1.customquesting.network.QuestCompleted;
import io.github.tjkdev1.customquesting.platform.client.ClientPlatform;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;

public final class CustomQuestingFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Fabric API registers only listeners with an id. ThemeLoader is in common, which can't import Fabric API.
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES)
                .registerReloadListener(new IdentifiableResourceReloadListener() {
                    @Override
                    public ResourceLocation getFabricId() {
                        return ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "themes");
                    }

                    @Override
                    public CompletableFuture<Void> reload(
                            PreparationBarrier barrier,
                            ResourceManager resources,
                            ProfilerFiller prepareProfiler,
                            ProfilerFiller applyProfiler,
                            Executor prepareExecutor,
                            Executor applyExecutor) {
                        return ThemeLoader.INSTANCE.reload(
                                barrier, resources, prepareProfiler, applyProfiler, prepareExecutor, applyExecutor);
                    }
                });
        // Fabric API calls configuration handlers on the network thread.
        ClientConfigurationNetworking.registerGlobalReceiver(
                ProtocolVersion.TYPE,
                (server, context) ->
                        context.client().execute(() -> context.responseSender().sendPacket(ProtocolVersion.current())));
        // Fabric API calls play handlers on the client thread.
        ClientPlayNetworking.registerGlobalReceiver(
                QuestCompleted.TYPE, (payload, context) -> QuestToasts.show(payload));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> EditorExportCommand.register(
                dispatcher,
                FabricLoader.getInstance().getConfigDir(),
                FabricClientCommandSource::sendFeedback,
                FabricClientCommandSource::sendError));
        ClientTickEvents.END_CLIENT_TICK.register(client -> ItemAtlasExport.tick());
        ClientPlayNetworking.registerGlobalReceiver(
                ChapterManifest.TYPE, (payload, context) -> SyncedBook.handle(payload));
        ClientPlayNetworking.registerGlobalReceiver(
                PublicChapter.TYPE, (payload, context) -> SyncedBook.handle(payload));
        ClientPlayNetworking.registerGlobalReceiver(
                ProgressUpdate.TYPE, (payload, context) -> SyncedBook.handle(payload));
        // Fabric API doesn't say which thread fires DISCONNECT.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(SyncedBook::disconnected));
        QuestBookScreen.register(ClientPlatform.CURRENT);
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            KeyBindingHelper.registerKeyBinding(UiTestKey.KEY);
            ClientTickEvents.END_CLIENT_TICK.register(UiTestKey::openScreenOnPress);
            ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
                    EditorCommand.register(dispatcher, FabricClientCommandSource::sendFeedback));
        }
    }
}
