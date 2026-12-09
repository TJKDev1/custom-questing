package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.EditorDataGameTests;
import io.github.tjkdev1.customquesting.gametest.NetworkGameTests;
import io.github.tjkdev1.customquesting.gametest.PermissionGameTests;
import io.github.tjkdev1.customquesting.platform.Platform;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.neoforge.common.IOUtilities;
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

    @GameTest(template = "empty")
    public static void modVersionsHaveMinecraft(GameTestHelper helper) {
        helper.assertValueEqual(Platform.CURRENT.modVersions().get("minecraft"), "1.21.1", "Minecraft's mod version");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void versionsCompareByNumber(GameTestHelper helper) {
        helper.assertTrue(Platform.CURRENT.compareVersions("1.9", "1.10") < 0, "1.9 should come before 1.10");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void failedTaskDoesNotStopLaterSavedDataWrites(GameTestHelper helper) {
        AtomicBoolean laterWriteRan = new AtomicBoolean();
        Platform.CURRENT.runAfterSavedDataWrites(() -> {
            throw new IllegalStateException("thrown on purpose by a GameTest");
        });
        IOUtilities.withIOWorker(() -> laterWriteRan.set(true));

        IOUtilities.waitUntilIOWorkerComplete();

        helper.assertTrue(laterWriteRan.get(), "a SavedData write queued after a failed task should run");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void modVersionIsTheNeoForgeJarVersion(GameTestHelper helper) {
        String version = Platform.CURRENT.modVersion();
        helper.assertTrue(version.endsWith("+1.21.1-neoforge"), "Expected a NeoForge mod version, got " + version);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void bookItemIsRegistered(GameTestHelper helper) {
        helper.assertTrue(
                BuiltInRegistries.ITEM.containsKey(CustomQuesting.BOOK_ITEM),
                "Expected the quest book item registered");
        helper.succeed();
    }

    @GameTestGenerator
    public static List<TestFunction> network() {
        return NetworkGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }

    @GameTestGenerator
    public static List<TestFunction> permissions() {
        return PermissionGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }

    @GameTestGenerator
    public static List<TestFunction> editorData() {
        return EditorDataGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }
}
