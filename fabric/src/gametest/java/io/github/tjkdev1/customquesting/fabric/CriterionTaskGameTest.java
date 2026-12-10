package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.gametest.CriterionTaskGameTests;
import io.github.tjkdev1.customquesting.gametest.GenericTaskGameTests;
import io.github.tjkdev1.customquesting.gametest.SubmissionGameTests;
import io.github.tjkdev1.customquesting.gametest.TaskShapeGameTests;
import java.util.List;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;

public final class CriterionTaskGameTest {
    @GameTestGenerator
    public static List<TestFunction> criterionTasks() {
        return CriterionTaskGameTests.create(FabricGameTest.EMPTY_STRUCTURE, FakePlayer::get, 1);
    }

    @GameTestGenerator
    public static List<TestFunction> genericTasks() {
        return GenericTaskGameTests.create(FabricGameTest.EMPTY_STRUCTURE);
    }

    @GameTestGenerator
    public static List<TestFunction> taskShapes() {
        return TaskShapeGameTests.create(FabricGameTest.EMPTY_STRUCTURE, FakePlayer::get);
    }

    @GameTestGenerator
    public static List<TestFunction> submissions() {
        return SubmissionGameTests.create(FabricGameTest.EMPTY_STRUCTURE);
    }
}
