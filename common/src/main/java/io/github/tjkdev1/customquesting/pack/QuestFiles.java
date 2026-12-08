package io.github.tjkdev1.customquesting.pack;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.ResourceFilterSection;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Spike stand-in for the quest index: the text of every JSON file under data/<namespace>/customquesting/, keyed by
// file id. A data pack load replaces all of it; reloadChanged applies changed files in the pack folder over the last
// load. Milestone 1 replaces this class with the quest loader. See docs/DESIGN.md#reloading.
public final class QuestFiles extends SimplePreparableReloadListener<QuestFiles.Loaded> {
    private static final Logger LOGGER = LoggerFactory.getLogger(QuestFiles.class);
    private static final String DIRECTORY = CustomQuesting.MOD_ID;
    private static final String EXTENSION = ".json";
    // Some file systems store modification times in whole seconds, FAT in steps of 2 s.
    private static final Duration TIME_STEP = Duration.ofSeconds(2);

    private final Path folder;
    private final Path data;
    private Map<ResourceLocation, String> files = Map.of();
    private Map<Path, Stamp> modified = Map.of();
    private List<Layer> layers = List.of();

    public QuestFiles(Path configDirectory) {
        this.folder = QuestPackSource.folder(configDirectory);
        this.data = folder.resolve(PackType.SERVER_DATA.getDirectory());
    }

    public Path folder() {
        return folder;
    }

    public Map<ResourceLocation, String> files() {
        return files;
    }

    @Override
    protected Loaded prepare(ResourceManager resources, ProfilerFiller profiler) {
        // Listed before the files are read, so a file written during the load counts as changed at the next
        // quest-only reload instead of being missed.
        Map<Path, Stamp> listed = listFolder();
        Map<ResourceLocation, String> texts = new HashMap<>();
        resources
                .listResources(DIRECTORY, id -> id.getPath().endsWith(EXTENSION))
                .forEach((id, resource) -> read(id, resource::open).ifPresent(text -> texts.put(id, text)));
        // Top first. Each pack's filter is read here once, not at every quest-only reload.
        List<Layer> layers = resources
                .listPacks()
                .map(pack -> new Layer(pack, filter(pack)))
                .toList()
                .reversed();
        return new Loaded(Map.copyOf(texts), listed, layers);
    }

    @Override
    protected void apply(Loaded loaded, ResourceManager resources, ProfilerFiller profiler) {
        files = loaded.files();
        modified = loaded.modified();
        layers = loaded.layers();
    }

    // Each changed file is looked up in the packs of the last data pack load, top first, as /reload would: a higher
    // pack still overrides the folder, a deleted file falls back to a lower pack, and a higher pack's filter hides
    // the copies below it. Returns the number of changed files.
    public int reloadChanged() {
        Map<Path, Stamp> listed = listFolder();
        Set<Path> changed = new HashSet<>(modified.keySet());
        changed.removeAll(listed.keySet());
        listed.forEach((path, stamp) -> {
            if (!unchanged(path, modified.get(path), stamp)) {
                changed.add(path);
            }
        });
        Map<ResourceLocation, String> updated = new HashMap<>(files);
        for (Path path : changed) {
            ResourceLocation id = fileId(path);
            if (id == null) {
                LOGGER.warn("Skipped {}: its path isn't a valid resource location", path);
                continue;
            }
            Optional<String> text = findTopmost(layers, id);
            if (text.isPresent()) {
                updated.put(id, text.get());
            } else {
                updated.remove(id);
            }
        }
        files = Map.copyOf(updated);
        modified = listed;
        return changed.size();
    }

    private Map<Path, Stamp> listFolder() {
        FileTime recent = FileTime.from(Instant.now().minus(TIME_STEP));
        Map<Path, Stamp> listed = new HashMap<>();
        if (!Files.isDirectory(data)) {
            return listed;
        }
        try (Stream<Path> namespaces = Files.list(data)) {
            for (Path namespace : namespaces.toList()) {
                Path directory = namespace.resolve(DIRECTORY);
                if (!Files.isDirectory(directory)) {
                    continue;
                }
                // walkFileTree passes the attributes that came with the directory listing. Asking each file for its
                // modification time made listing 1,000 files on Windows 16 times slower.
                Files.walkFileTree(directory, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                        if (attributes.isRegularFile() && file.toString().endsWith(EXTENSION)) {
                            FileTime time = attributes.lastModifiedTime();
                            @Nullable ByteBuffer content = time.compareTo(recent) >= 0 ? readBytes(file) : null;
                            listed.put(file, new Stamp(time, attributes.size(), content));
                        }
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
        } catch (IOException e) {
            // The next quest-only reload then treats every file as changed and reads them all.
            LOGGER.error("Can't list the quest files in {}", data, e);
            return Map.of();
        }
        return listed;
    }

    // A file written within one time step before the last listing can be rewritten with the same time and size, so
    // its content was kept then and is compared now.
    private static boolean unchanged(Path file, @Nullable Stamp before, Stamp now) {
        if (before == null || !before.time().equals(now.time()) || before.size() != now.size()) {
            return false;
        }
        ByteBuffer kept = before.content();
        if (kept == null) {
            return true;
        }
        return kept.equals(now.content() != null ? now.content() : readBytes(file));
    }

    private static @Nullable ByteBuffer readBytes(Path file) {
        try {
            return ByteBuffer.wrap(Files.readAllBytes(file));
        } catch (IOException e) {
            LOGGER.warn("Can't read {}: {}", file, e.getMessage());
            return null;
        }
    }

    private @Nullable ResourceLocation fileId(Path file) {
        Path relative = data.relativize(file);
        String path = relative.subpath(1, relative.getNameCount()).toString().replace('\\', '/');
        return ResourceLocation.tryBuild(relative.getName(0).toString(), path);
    }

    private static Optional<String> findTopmost(List<Layer> layers, ResourceLocation id) {
        for (Layer layer : layers) {
            IoSupplier<InputStream> resource = layer.pack().getResource(PackType.SERVER_DATA, id);
            if (resource != null) {
                return read(id, resource);
            }
            if (layer.filters(id)) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private static @Nullable ResourceFilterSection filter(PackResources pack) {
        try {
            return pack.getMetadataSection(ResourceFilterSection.TYPE);
        } catch (IOException e) {
            LOGGER.error("Can't read the filter section of pack {}", pack.packId(), e);
            return null;
        }
    }

    private static Optional<String> read(ResourceLocation id, IoSupplier<InputStream> resource) {
        try (InputStream stream = resource.get()) {
            return Optional.of(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            LOGGER.warn("Skipped {}: {}", id, e.getMessage());
            return Optional.empty();
        }
    }

    record Loaded(Map<ResourceLocation, String> files, Map<Path, Stamp> modified, List<Layer> layers) {}

    // content is set only for a file written within TIME_STEP before it was listed.
    record Stamp(FileTime time, long size, @Nullable ByteBuffer content) {}

    record Layer(PackResources pack, @Nullable ResourceFilterSection filter) {
        // The same test MultiPackResourceManager makes: any pattern matches the namespace and any pattern the path.
        boolean filters(ResourceLocation id) {
            return filter != null
                    && filter.isNamespaceFiltered(id.getNamespace())
                    && filter.isPathFiltered(id.getPath());
        }
    }
}
