package io.github.tjkdev1.customquesting.fabric.compat.argonauts;

import io.github.tjkdev1.customquesting.compat.argonauts.ArgonautsGameTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;

public final class ArgonautsGameTest {
    // Only runGameTestWithArgonauts leaves Argonauts enabled.
    @GameTestGenerator
    public static List<TestFunction> argonauts() {
        if (!FabricLoader.getInstance().isModLoaded("argonauts")) {
            return List.of();
        }
        return new ArgonautsGameTests().create(FabricGameTest.EMPTY_STRUCTURE);
    }
}
