package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.QuestPackGameTests;
import java.util.List;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder(CustomQuesting.MOD_ID)
public final class QuestPackGameTest {
    private QuestPackGameTest() {}

    @GameTestGenerator
    public static List<TestFunction> questPack() {
        return QuestPackGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }
}
