package io.github.tjkdev1.customquesting.neoforge.compat.kubejs;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.compat.kubejs.KubeJsGameTests;
import java.util.List;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder(CustomQuesting.MOD_ID)
public final class KubeJsGameTest {
    private KubeJsGameTest() {}

    // Only runGameTestWithKubeJs installs KubeJS.
    @GameTestGenerator
    public static List<TestFunction> kubeJs() {
        if (!ModList.get().isLoaded("kubejs")) {
            return List.of();
        }
        return KubeJsGameTests.create(CustomQuesting.MOD_ID + ":empty");
    }
}
