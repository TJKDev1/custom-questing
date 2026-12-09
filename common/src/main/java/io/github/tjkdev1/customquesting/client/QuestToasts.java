package io.github.tjkdev1.customquesting.client;

import io.github.tjkdev1.customquesting.client.theme.Theme;
import io.github.tjkdev1.customquesting.client.theme.ThemeLoader;
import io.github.tjkdev1.customquesting.client.ui.UiSound;
import io.github.tjkdev1.customquesting.network.QuestCompleted;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

// See docs/DESIGN.md#sounds-and-toasts.
public final class QuestToasts {
    private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId();

    private QuestToasts() {}

    // Runs on the client thread. The client doesn't know the book's theme yet, so the sounds come from the default
    // theme, which a resource pack can change.
    public static void show(QuestCompleted completed) {
        Theme.Sounds sounds = ThemeLoader.INSTANCE.find(ThemeLoader.DEFAULT).sounds();
        String heading = completed.rewardsReady()
                ? "customquesting.message.rewards_ready"
                : "customquesting.message.quest_completed";
        Minecraft.getInstance()
                .getToasts()
                .addToast(new SystemToast(TOAST, Component.translatable(heading), completed.title()));
        UiSound.play(completed.rewardsReady() ? sounds.rewardsReady() : sounds.questCompleted(), 1.0F);
    }
}
