package io.github.tjkdev1.customquesting.neoforge.compat.ftbteams;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.compat.ftbteams.FtbTeamsGameTests;
import java.util.List;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder(CustomQuesting.MOD_ID)
public final class FtbTeamsGameTest {
    private FtbTeamsGameTest() {}

    // Only runGameTestWithFtbTeams installs FTB Teams.
    @GameTestGenerator
    public static List<TestFunction> ftbTeams() {
        if (!ModList.get().isLoaded("ftbteams")) {
            return List.of();
        }
        return new FtbTeamsGameTests().create(CustomQuesting.MOD_ID + ":empty");
    }
}
