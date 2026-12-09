package io.github.tjkdev1.customquesting.gametest;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.Util;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.server.MinecraftServer;

public final class TestReloads {
    // A reload whose background work fails to finish never completes, so the wait needs a limit.
    private static final long TIMEOUT_SECONDS = 30;

    private TestReloads() {}

    // Blocks the server thread until the reload is done, running server tasks meanwhile, as
    // MinecraftServer.reloadResources does when called on the server thread: the reload's apply step is one of them.
    // Waiting a number of ticks instead isn't enough, because the GameTest server doesn't sleep between ticks.
    public static void waitFor(MinecraftServer server, CompletableFuture<Void> reload) {
        long deadline = Util.getNanos() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        server.managedBlock(() -> reload.isDone() || Util.getNanos() > deadline);
        if (!reload.isDone()) {
            throw new GameTestAssertException("Expected the reload to finish within " + TIMEOUT_SECONDS + " s");
        }
        reload.join();
    }
}
