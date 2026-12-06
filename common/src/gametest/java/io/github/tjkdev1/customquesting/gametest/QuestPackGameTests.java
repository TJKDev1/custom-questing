package io.github.tjkdev1.customquesting.gametest;

import io.github.tjkdev1.customquesting.pack.QuestPackSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.WorldDataConfiguration;

// Each loader registers these through a @GameTestGenerator method and passes the id of its own empty structure. The
// GameTest server selects every available pack, so these tests configure packs the way world loading does instead of
// relying on that.
public final class QuestPackGameTests {
    // The tests change the server's pack selection and restore it, so they run in a batch of their own.
    private static final String BATCH = "customquesting_pack";

    private QuestPackGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(
                test(emptyStructure, "packisrequiredandloaded", server -> {
                    Pack pack = server.getPackRepository().getPack(QuestPackSource.PACK_ID);
                    if (pack == null || !pack.isRequired()) {
                        throw new GameTestAssertException("Expected " + QuestPackSource.PACK_ID + " to be required");
                    }
                    assertEnabled(server.getWorldData().getDataConfiguration(), "the running world");
                    if (server.getResourceManager()
                            .listPacks()
                            .noneMatch(p -> p.packId().equals(QuestPackSource.PACK_ID))) {
                        throw new GameTestAssertException(
                                "Expected the server's resources to include " + QuestPackSource.PACK_ID);
                    }
                }),
                test(
                        emptyStructure,
                        "freshworldenablespack",
                        server -> assertEnabled(
                                MinecraftServer.configurePackRepository(
                                        server.getPackRepository(), WorldDataConfiguration.DEFAULT, true, false),
                                "a fresh world")),
                test(emptyStructure, "worldthatdisabledpackstillenablesit", server -> {
                    DataPackConfig disabled = new DataPackConfig(List.of("vanilla"), List.of(QuestPackSource.PACK_ID));
                    assertEnabled(
                            MinecraftServer.configurePackRepository(
                                    server.getPackRepository(),
                                    new WorldDataConfiguration(disabled, FeatureFlags.DEFAULT_FLAGS),
                                    false,
                                    false),
                            "a world whose level.dat disables it");
                }),
                test(emptyStructure, "deselectingpackleavesitselected", server -> {
                    PackRepository packs = server.getPackRepository();
                    List<String> others = new ArrayList<>(packs.getSelectedIds());
                    others.remove(QuestPackSource.PACK_ID);
                    packs.setSelected(others);
                    if (!packs.getSelectedIds().contains(QuestPackSource.PACK_ID)) {
                        throw new GameTestAssertException("Expected " + QuestPackSource.PACK_ID
                                + " to stay selected, but got " + packs.getSelectedIds());
                    }
                }));
    }

    private static TestFunction test(String structure, String name, Consumer<MinecraftServer> body) {
        return new TestFunction(BATCH, "questpack." + name, structure, 100, 0L, true, helper -> {
            run(helper, body);
            helper.succeed();
        });
    }

    private static void run(GameTestHelper helper, Consumer<MinecraftServer> body) {
        MinecraftServer server = helper.getLevel().getServer();
        PackRepository packs = server.getPackRepository();
        Collection<String> selected = new ArrayList<>(packs.getSelectedIds());
        try {
            body.accept(server);
        } finally {
            packs.setSelected(selected);
        }
    }

    private static void assertEnabled(WorldDataConfiguration configuration, String world) {
        List<String> enabled = configuration.dataPacks().getEnabled();
        if (!enabled.contains(QuestPackSource.PACK_ID)) {
            throw new GameTestAssertException(
                    "Expected " + world + " to enable " + QuestPackSource.PACK_ID + ", but it enabled " + enabled);
        }
    }
}
