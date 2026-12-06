package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.platform.Platform;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CustomQuesting.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlatformGameTest {
    private PlatformGameTest() {}

    @GameTest(template = "empty")
    public static void platformIsNeoForge(GameTestHelper helper) {
        helper.assertValueEqual(Platform.CURRENT.loaderName(), "NeoForge", "the platform's loader name");
        helper.succeed();
    }
}
