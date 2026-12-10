package io.github.tjkdev1.customquesting.client;

import io.github.tjkdev1.customquesting.client.theme.Theme;
import io.github.tjkdev1.customquesting.client.theme.ThemeLoader;
import io.github.tjkdev1.customquesting.client.ui.UiSound;
import io.github.tjkdev1.customquesting.network.QuestCompleted;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

// See docs/DESIGN.md#sounds-and-toasts.
public final class QuestToasts {
    private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId();

    private QuestToasts() {}

    // Runs on the client thread.
    public static void show(QuestCompleted completed) {
        ResourceLocation theme = completed.theme();
        Theme.Sounds sounds = ThemeLoader.INSTANCE
                .find(theme == null ? ThemeLoader.DEFAULT : theme)
                .sounds();
        String heading = completed.rewardsReady()
                ? "customquesting.message.rewards_ready"
                : "customquesting.message.quest_completed";
        Minecraft.getInstance()
                .getToasts()
                .addToast(new SystemToast(TOAST, Component.translatable(heading), completed.title()));
        UiSound.play(completed.rewardsReady() ? sounds.rewardsReady() : sounds.questCompleted(), 1.0F);
    }
}
