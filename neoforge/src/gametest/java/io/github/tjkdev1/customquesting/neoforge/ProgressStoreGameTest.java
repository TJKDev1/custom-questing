package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.ProgressStoreGameTests;
import java.util.List;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder(CustomQuesting.MOD_ID)
public final class ProgressStoreGameTest {
    private ProgressStoreGameTest() {}

    @GameTestGenerator
    public static List<TestFunction> progressStore() {
        return ProgressStoreGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }
}
