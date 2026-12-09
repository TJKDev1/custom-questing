package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.gametest.RewardGameTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;

public final class RewardGameTest {
    @GameTestGenerator
    public static List<TestFunction> rewards() {
        return RewardGameTests.create(FabricGameTest.EMPTY_STRUCTURE);
    }
}
