package io.github.tjkdev1.customquesting.fabric.client;

import io.github.tjkdev1.customquesting.client.UiTestKey;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;

// Fabric API is on the classpath only in development runs, so only this class may name it, and only
// CustomQuestingFabricClient's development check may load this class.
final class DevelopmentKeys {
    private DevelopmentKeys() {}

    static void register() {
        KeyBindingHelper.registerKeyBinding(UiTestKey.KEY);
        ClientTickEvents.END_CLIENT_TICK.register(UiTestKey::openScreenOnPress);
    }
}
