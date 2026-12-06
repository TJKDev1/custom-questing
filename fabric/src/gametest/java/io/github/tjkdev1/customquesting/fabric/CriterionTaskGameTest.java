package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.gametest.CriterionTaskGameTests;
import io.github.tjkdev1.customquesting.gametest.GenericTaskGameTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;

public final class CriterionTaskGameTest {
    @GameTestGenerator
    public static List<TestFunction> criterionTasks() {
        return CriterionTaskGameTests.create(FabricGameTest.EMPTY_STRUCTURE);
    }

    @GameTestGenerator
    public static List<TestFunction> genericTasks() {
        return GenericTaskGameTests.create(FabricGameTest.EMPTY_STRUCTURE);
    }
}
