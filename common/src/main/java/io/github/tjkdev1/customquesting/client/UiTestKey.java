package io.github.tjkdev1.customquesting.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tjkdev1.customquesting.client.render.FontGlyphAdvances;
import io.github.tjkdev1.customquesting.client.ui.TextClipboard;
import io.github.tjkdev1.customquesting.client.ui.UiTestScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

// Opens the UI toolkit test screen. The loaders register it only in development runs, so players never see it.
public final class UiTestKey {
    public static final KeyMapping KEY =
            new KeyMapping("customquesting.config.key.ui_test", InputConstants.KEY_U, "customquesting.config.keys");

    private UiTestKey() {}

    public static void openScreenOnPress(Minecraft minecraft) {
        while (KEY.consumeClick()) {
            minecraft.setScreen(new UiTestScreen(
                    new FontGlyphAdvances(minecraft.font.getSplitter()), TextClipboard.of(minecraft.keyboardHandler)));
        }
    }
}
