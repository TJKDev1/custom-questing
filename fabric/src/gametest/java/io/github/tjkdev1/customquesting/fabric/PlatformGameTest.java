package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.gametest.PermissionGameTests;
import io.github.tjkdev1.customquesting.platform.Platform;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;

public final class PlatformGameTest implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void platformIsFabric(GameTestHelper helper) {
        helper.assertValueEqual(Platform.CURRENT.loaderName(), "Fabric", "the platform's loader name");
        helper.succeed();
    }

    @GameTestGenerator
    public static List<TestFunction> permissions() {
        return PermissionGameTests.create(EMPTY_STRUCTURE);
    }
}
