package io.github.tjkdev1.customquesting.pack;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_DELETE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Runs the quest-only reload on the server thread once the pack folder has had no change for DELAY, so a save that
// writes several files runs one reload. See docs/EDITORS.md#live-sync.
public final class PackWatcher {
    private static final Logger LOGGER = LoggerFactory.getLogger(PackWatcher.class);
    // An editor saving a chapter writes its files within a few milliseconds of each other.
    static final Duration DELAY = Duration.ofMillis(250);

    private static @Nullable PackWatcher running;

    private final WatchService service;
    private final Executor serverThread;
    private final Runnable reload;
    private final Thread thread;
    // MinecraftServer.execute runs a task on the calling thread once the server has stopped.
    private volatile boolean closed;

    private PackWatcher(WatchService service, Executor serverThread, Runnable reload) {
        this.service = service;
        this.serverThread = serverThread;
        this.reload = reload;
        this.thread = Thread.ofPlatform()
                .name("Custom Questing pack watcher")
                .daemon()
                .unstarted(this::run);
    }

    // Only an integrated server watches. On the others, /customquesting reload runs the quest-only reload.
    public static void serverStarted(MinecraftServer server, QuestLoader loader) {
        if (server.isSingleplayer()) {
            running = start(loader.folder(), server, () -> loader.reloadChanged(server))
                    .orElse(null);
        }
    }

    public static void serverStopping() {
        if (running != null) {
            running.close();
            running = null;
        }
    }

    static Optional<PackWatcher> start(Path folder, Executor serverThread, Runnable reload) {
        WatchService service;
        try {
            service = folder.getFileSystem().newWatchService();
        } catch (IOException e) {
            LOGGER.error("Can't watch {}, so run /customquesting reload after editing it", folder, e);
            return Optional.empty();
        }
        PackWatcher watcher = new PackWatcher(service, serverThread, reload);
        try {
            watcher.registerTree(folder);
        } catch (IOException e) {
            LOGGER.error("Can't watch {}, so run /customquesting reload after editing it", folder, e);
            watcher.close();
            return Optional.empty();
        }
        watcher.thread.start();
        return Optional.of(watcher);
    }

    void close() {
        closed = true;
        try {
            service.close();
        } catch (IOException e) {
            LOGGER.warn("Can't close the watch on the pack folder: {}", e.getMessage());
        }
    }

    private void run() {
        try {
            while (true) {
                boolean changed = handle(service.take());
                for (@Nullable WatchKey key = poll(); key != null; key = poll()) {
                    changed |= handle(key);
                }
                if (changed) {
                    serverThread.execute(this::reloadIfOpen);
                }
            }
        } catch (ClosedWatchServiceException | InterruptedException e) {
            LOGGER.debug("Stopped watching the pack folder");
        } catch (RuntimeException e) {
            LOGGER.error("Stopped watching the pack folder, so run /customquesting reload after editing it", e);
        }
    }

    private @Nullable WatchKey poll() throws InterruptedException {
        return service.poll(DELAY.toMillis(), TimeUnit.MILLISECONDS);
    }

    // The quest-only reload lists the whole folder, so a file written in a new directory before it's registered
    // still loads. Returns false if the only events are directories reported as modified: Windows reports those when
    // a file in them is read, which the reload itself does.
    private boolean handle(WatchKey key) {
        Path directory = (Path) key.watchable();
        boolean changed = false;
        for (WatchEvent<?> event : key.pollEvents()) {
            // An OVERFLOW event has no context.
            Path path = event.context() instanceof Path name ? directory.resolve(name) : directory;
            boolean isDirectory = Files.isDirectory(path);
            if (event.kind().equals(ENTRY_CREATE) && isDirectory) {
                try {
                    registerTree(path);
                } catch (IOException e) {
                    LOGGER.warn("Can't watch {}: {}", path, e.getMessage());
                }
            }
            changed |= !(event.kind().equals(ENTRY_MODIFY) && isDirectory);
        }
        key.reset();
        return changed;
    }

    // WatchService watches one directory, not its subdirectories.
    private void registerTree(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes)
                    throws IOException {
                directory.register(service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void reloadIfOpen() {
        if (!closed) {
            reload.run();
        }
    }
}
