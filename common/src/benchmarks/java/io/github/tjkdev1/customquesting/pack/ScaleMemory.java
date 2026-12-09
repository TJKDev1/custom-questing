package io.github.tjkdev1.customquesting.pack;

import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

// Measures the heap a QuestLoader holds after loading the scale fixture, and fails above the budget in
// docs/DESIGN.md#budgets. Run by ./gradlew :common:scaleMemory.
public final class ScaleMemory {
    private static final long BUDGET = 64L << 20;

    private ScaleMemory() {}

    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Path config = ScalePack.copyFixture();
        // The first load initializes the classes and caches any load needs, so the difference below is only what the
        // second load keeps.
        ScalePack.load(config);
        long before = usedAfterGc();
        QuestLoader loader = ScalePack.load(config);
        long held = usedAfterGc() - before;
        String result = String.format(
                Locale.ROOT,
                "The loaded scale fixture holds %.1f MB for %d quests; the budget is %d MB",
                held / 1048576.0,
                // Uses the loader after the measurement, so it can't be collected before it.
                loader.index().size(),
                BUDGET >> 20);
        if (held > BUDGET) {
            throw new IllegalStateException(result);
        }
        System.out.println(result);
    }

    private static long usedAfterGc() {
        // One full collection can leave objects that a finalizer or reference queue frees for the next.
        for (int i = 0; i < 3; i++) {
            System.gc();
        }
        return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
    }
}
