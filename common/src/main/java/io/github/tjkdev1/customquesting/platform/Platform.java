package io.github.tjkdev1.customquesting.platform;

import java.util.ServiceLoader;
import net.minecraft.commands.CommandSourceStack;

public interface Platform {
    Platform CURRENT = ServiceLoader.load(Platform.class)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("No " + Platform.class.getName() + " in META-INF/services"));

    String loaderName();

    default boolean hasPermission(CommandSourceStack source, QuestPermission permission) {
        return permission.isGrantedByDefault(source);
    }

    // Runs the task after the SavedData file writes queued so far, on the thread that runs them. Vanilla writes them
    // on the thread that saves, so the task runs now. NeoForge writes them on its IO worker.
    default void runAfterSavedDataWrites(Runnable task) {
        task.run();
    }
}
