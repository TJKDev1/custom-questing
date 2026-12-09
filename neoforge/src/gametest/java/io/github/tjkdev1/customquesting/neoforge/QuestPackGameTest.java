package io.github.tjkdev1.customquesting.neoforge;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.gametest.PackEditGameTests;
import io.github.tjkdev1.customquesting.gametest.QuestPackGameTests;
import io.github.tjkdev1.customquesting.gametest.QuestReloadGameTests;
import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CustomQuesting.MOD_ID)
@PrefixGameTestTemplate(false)
public final class QuestPackGameTest {
    private QuestPackGameTest() {}

    @GameTestGenerator
    public static List<TestFunction> questPack() {
        return QuestPackGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }

    @GameTestGenerator
    public static List<TestFunction> questReload() {
        return QuestReloadGameTests.create(
                CustomQuesting.MOD_ID + ":empty", CustomQuestingNeoForge.QUEST_LOADER, FMLPaths.CONFIGDIR.get());
    }

    @GameTestGenerator
    public static List<TestFunction> packEdit() {
        return PackEditGameTests.create(CustomQuesting.MOD_ID + ":empty", FMLPaths.CONFIGDIR.get());
    }

    // Only NeoForge builds this repository without the quest pack. On Fabric, a client mixin on KnownPacksManager,
    // where the repository is used, takes the pack out, and a server GameTest can't reach it.
    @GameTest(template = "empty")
    public static void trustedRepositoryHasNoQuestPack(GameTestHelper helper) {
        PackRepository trusted = ServerPacksSource.createVanillaTrustedRepository();
        trusted.reload();
        helper.assertTrue(
                trusted.getPack(QuestPackSource.PACK_ID) == null,
                "Expected the trusted repository to have no " + QuestPackSource.PACK_ID);
        helper.succeed();
    }
}
