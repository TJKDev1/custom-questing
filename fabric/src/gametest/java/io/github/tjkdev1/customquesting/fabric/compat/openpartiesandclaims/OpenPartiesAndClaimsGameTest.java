package io.github.tjkdev1.customquesting.fabric.compat.openpartiesandclaims;

import io.github.tjkdev1.customquesting.compat.openpartiesandclaims.OpenPartiesAndClaimsGameTests;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;

public final class OpenPartiesAndClaimsGameTest implements ModInitializer {
    // SERVER_STARTING fires before MinecraftServer.loadLevel, where the mod starts.
    @Override
    public void onInitialize() {
        if (FabricLoader.getInstance().isModLoaded("openpartiesandclaims")) {
            ServerLifecycleEvents.SERVER_STARTING.register(OpenPartiesAndClaimsGameTests::addProfileCache);
        }
    }

    // Only runGameTestWithOpenPartiesAndClaims leaves Open Parties and Claims enabled.
    @GameTestGenerator
    public static List<TestFunction> openPartiesAndClaims() {
        if (!FabricLoader.getInstance().isModLoaded("openpartiesandclaims")) {
            return List.of();
        }
        return new OpenPartiesAndClaimsGameTests().create(FabricGameTest.EMPTY_STRUCTURE);
    }
}
