package io.github.tjkdev1.customquesting.neoforge.compat.openpartiesandclaims;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.compat.openpartiesandclaims.OpenPartiesAndClaimsGameTests;
import java.util.List;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;

@GameTestHolder(CustomQuesting.MOD_ID)
@EventBusSubscriber(modid = CustomQuesting.MOD_ID)
public final class OpenPartiesAndClaimsGameTest {
    private OpenPartiesAndClaimsGameTest() {}

    // Runs before the mod's own listener, which has the default priority.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void addProfileCache(ServerAboutToStartEvent event) {
        if (ModList.get().isLoaded("openpartiesandclaims")) {
            OpenPartiesAndClaimsGameTests.addProfileCache(event.getServer());
        }
    }

    // Only runGameTestWithOpenPartiesAndClaims installs Open Parties and Claims.
    @GameTestGenerator
    public static List<TestFunction> openPartiesAndClaims() {
        if (!ModList.get().isLoaded("openpartiesandclaims")) {
            return List.of();
        }
        return new OpenPartiesAndClaimsGameTests().create(CustomQuesting.MOD_ID + ":empty");
    }
}
