package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.CriterionTaskGameTests;
import io.github.tjkdev1.customquesting.gametest.GenericTaskGameTests;
import io.github.tjkdev1.customquesting.gametest.SubmissionGameTests;
import io.github.tjkdev1.customquesting.gametest.TaskShapeGameTests;
import java.util.List;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder(CustomQuesting.MOD_ID)
public final class CriterionTaskGameTest {
    private CriterionTaskGameTest() {}

    @GameTestGenerator
    public static List<TestFunction> criterionTasks() {
        return CriterionTaskGameTests.create(CustomQuesting.MOD_ID + ":empty", FakePlayerFactory::get, 0);
    }

    @GameTestGenerator
    public static List<TestFunction> genericTasks() {
        return GenericTaskGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }

    @GameTestGenerator
    public static List<TestFunction> taskShapes() {
        return TaskShapeGameTests.create(CustomQuesting.MOD_ID + ":empty", FakePlayerFactory::get);
    }

    @GameTestGenerator
    public static List<TestFunction> submissions() {
        return SubmissionGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }
}
