package io.github.tjkdev1.customquesting.platform;

import java.util.Map;
import java.util.ServiceLoader;
import net.minecraft.commands.CommandSourceStack;

public interface Platform {
    Platform CURRENT = ServiceLookup.required(
            ServiceLoader.load(Platform.class).findFirst().orElse(null), Platform.class);

    String loaderName();

    // Every loaded mod's id and version.
    Map<String, String> modVersions();

    // Orders two mod versions the way the loader orders them in dependency ranges.
    int compareVersions(String first, String second);

    default boolean hasPermission(CommandSourceStack source, QuestPermission permission) {
        return permission.isGrantedByDefault(source);
    }

    // Runs the task after the SavedData file writes queued so far, on the thread that runs them. Vanilla writes them
    // on the thread that saves, so the task runs now. NeoForge writes them on its IO worker.
    default void runAfterSavedDataWrites(Runnable task) {
        task.run();
    }
}
