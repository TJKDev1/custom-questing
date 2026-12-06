package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.CriterionTaskGameTests;
import java.util.List;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder(CustomQuesting.MOD_ID)
public final class CriterionTaskGameTest {
    private CriterionTaskGameTest() {}

    @GameTestGenerator
    public static List<TestFunction> criterionTasks() {
        return CriterionTaskGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }
}
