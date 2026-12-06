package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.platform.Platform;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class PlatformGameTest implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void platformIsFabric(GameTestHelper helper) {
        helper.assertValueEqual(Platform.CURRENT.loaderName(), "Fabric", "the platform's loader name");
        helper.succeed();
    }
}
