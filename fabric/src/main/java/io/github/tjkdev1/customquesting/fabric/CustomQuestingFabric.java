package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.CustomQuesting;
import net.fabricmc.api.ModInitializer;

public final class CustomQuestingFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        CustomQuesting.init();
    }
}
