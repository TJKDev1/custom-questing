package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import net.neoforged.fml.common.Mod;

@Mod(CustomQuesting.MOD_ID)
public final class CustomQuestingNeoForge {
    public CustomQuestingNeoForge() {
        CustomQuesting.init();
    }
}
