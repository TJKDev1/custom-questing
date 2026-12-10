package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.gametest.ProgressSyncGameTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;

public final class ProgressSyncGameTest {
    // FabricPlatform sends payloads without checking the player's channels.
    @GameTestGenerator
    public static List<TestFunction> progressSync() {
        return ProgressSyncGameTests.create(FabricGameTest.EMPTY_STRUCTURE, player -> {});
    }
}
