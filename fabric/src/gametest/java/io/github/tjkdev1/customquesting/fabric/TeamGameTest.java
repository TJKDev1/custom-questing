package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.gametest.TeamGameTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;

public final class TeamGameTest {
    @GameTestGenerator
    public static List<TestFunction> teams() {
        return TeamGameTests.create(FabricGameTest.EMPTY_STRUCTURE);
    }
}
