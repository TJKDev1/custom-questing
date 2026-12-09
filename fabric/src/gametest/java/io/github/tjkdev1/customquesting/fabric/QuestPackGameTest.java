package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.gametest.PackEditGameTests;
import io.github.tjkdev1.customquesting.gametest.QuestPackGameTests;
import io.github.tjkdev1.customquesting.gametest.QuestReloadGameTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;

public final class QuestPackGameTest {
    @GameTestGenerator
    public static List<TestFunction> questPack() {
        return QuestPackGameTests.create(FabricGameTest.EMPTY_STRUCTURE);
    }

    @GameTestGenerator
    public static List<TestFunction> questReload() {
        return QuestReloadGameTests.create(
                FabricGameTest.EMPTY_STRUCTURE,
                CustomQuestingFabric.QUEST_LOADER,
                FabricLoader.getInstance().getConfigDir(),
                // FabricPlatform sends payloads without checking the player's channels.
                player -> {});
    }

    @GameTestGenerator
    public static List<TestFunction> packEdit() {
        return PackEditGameTests.create(
                FabricGameTest.EMPTY_STRUCTURE, FabricLoader.getInstance().getConfigDir());
    }
}
