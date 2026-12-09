package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.EditorDataGameTests;
import io.github.tjkdev1.customquesting.gametest.NetworkGameTests;
import io.github.tjkdev1.customquesting.gametest.PermissionGameTests;
import io.github.tjkdev1.customquesting.platform.Platform;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.registries.BuiltInRegistries;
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

    @GameTest(template = EMPTY_STRUCTURE)
    public void modVersionsHaveMinecraft(GameTestHelper helper) {
        helper.assertValueEqual(Platform.CURRENT.modVersions().get("minecraft"), "1.21.1", "Minecraft's mod version");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void versionsCompareByNumber(GameTestHelper helper) {
        helper.assertTrue(Platform.CURRENT.compareVersions("1.9", "1.10") < 0, "1.9 should come before 1.10");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void modVersionIsTheFabricJarVersion(GameTestHelper helper) {
        String version = Platform.CURRENT.modVersion();
        helper.assertTrue(version.endsWith("+1.21.1-fabric"), "Expected a Fabric mod version, got " + version);
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void bookItemIsRegistered(GameTestHelper helper) {
        helper.assertTrue(
                BuiltInRegistries.ITEM.containsKey(CustomQuesting.BOOK_ITEM),
                "Expected the quest book item registered");
        helper.succeed();
    }

    @GameTestGenerator
    public static List<TestFunction> network() {
        return NetworkGameTests.create(EMPTY_STRUCTURE);
    }

    @GameTestGenerator
    public static List<TestFunction> permissions() {
        return PermissionGameTests.create(EMPTY_STRUCTURE);
    }

    @GameTestGenerator
    public static List<TestFunction> editorData() {
        return EditorDataGameTests.create(EMPTY_STRUCTURE);
    }
}
