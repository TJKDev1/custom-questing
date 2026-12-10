package io.github.tjkdev1.customquesting.neoforge.compat.argonauts;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.compat.argonauts.ArgonautsGameTests;
import java.util.List;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder(CustomQuesting.MOD_ID)
public final class ArgonautsGameTest {
    private ArgonautsGameTest() {}

    // Only runGameTestWithArgonauts installs Argonauts.
    @GameTestGenerator
    public static List<TestFunction> argonauts() {
        if (!ModList.get().isLoaded("argonauts")) {
            return List.of();
        }
        return new ArgonautsGameTests().create(CustomQuesting.MOD_ID + ":empty");
    }
}
