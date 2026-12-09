package io.github.tjkdev1.customquesting.fabric.compat.ftbteams;

import io.github.tjkdev1.customquesting.compat.ftbteams.FtbTeamsGameTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;

public final class FtbTeamsGameTest {
    // Only runGameTestWithFtbTeams leaves FTB Teams enabled.
    @GameTestGenerator
    public static List<TestFunction> ftbTeams() {
        if (!FabricLoader.getInstance().isModLoaded("ftbteams")) {
            return List.of();
        }
        return new FtbTeamsGameTests().create(FabricGameTest.EMPTY_STRUCTURE);
    }
}
