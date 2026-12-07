package io.github.tjkdev1.customquesting.fabric.client;

import io.github.tjkdev1.customquesting.client.UiTestKey;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;

public final class CustomQuestingFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            KeyBindingHelper.registerKeyBinding(UiTestKey.KEY);
            ClientTickEvents.END_CLIENT_TICK.register(UiTestKey::openScreenOnPress);
        }
    }
}
