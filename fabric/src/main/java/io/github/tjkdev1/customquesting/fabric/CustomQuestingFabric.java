package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.pack.QuestFiles;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

public final class CustomQuestingFabric implements ModInitializer {
    // One per game: every data pack load and every quest-only reload goes through it.
    public static final QuestFiles QUEST_FILES =
            new QuestFiles(FabricLoader.getInstance().getConfigDir());

    @Override
    public void onInitialize() {
        CustomQuesting.init();
    }
}
