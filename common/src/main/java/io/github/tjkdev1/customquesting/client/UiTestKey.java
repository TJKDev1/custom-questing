package io.github.tjkdev1.customquesting.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tjkdev1.customquesting.client.render.FontGlyphAdvances;
import io.github.tjkdev1.customquesting.client.theme.ThemeLoader;
import io.github.tjkdev1.customquesting.client.ui.TextClipboard;
import io.github.tjkdev1.customquesting.client.ui.UiTestScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

// Opens the UI toolkit test screen. The loaders register it only in development runs, so players never see it.
public final class UiTestKey {
    public static final KeyMapping KEY =
            new KeyMapping("customquesting.config.key.ui_test", InputConstants.KEY_U, "customquesting.config.keys");

    private UiTestKey() {}

    public static void openScreenOnPress(Minecraft minecraft) {
        while (KEY.consumeClick()) {
            ResourceLocation font =
                    ThemeLoader.INSTANCE.find(ThemeLoader.DEFAULT).font();
            minecraft.setScreen(new UiTestScreen(
                    new FontGlyphAdvances(minecraft.font.getSplitter(), Style.EMPTY.withFont(font)),
                    TextClipboard.of(minecraft.keyboardHandler),
                    font));
        }
    }
}
