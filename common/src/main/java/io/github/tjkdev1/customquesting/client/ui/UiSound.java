package io.github.tjkdev1.customquesting.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

public final class UiSound {
    private UiSound() {}

    // The sound event needn't be registered: the sound manager finds it by id in the resource packs' sounds.json files.
    // Vanilla's buttons play their click at volume 0.25 and its toasts their sounds at 1.
    public static void play(ResourceLocation soundEvent, float volume) {
        Minecraft.getInstance()
                .getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(soundEvent), 1.0F, volume));
    }
}
