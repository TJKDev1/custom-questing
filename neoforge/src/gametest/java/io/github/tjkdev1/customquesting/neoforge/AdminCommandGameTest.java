package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.AdminCommandGameTests;
import java.util.List;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder(CustomQuesting.MOD_ID)
public final class AdminCommandGameTest {
    private AdminCommandGameTest() {}

    @GameTestGenerator
    public static List<TestFunction> adminCommands() {
        return AdminCommandGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }
}
