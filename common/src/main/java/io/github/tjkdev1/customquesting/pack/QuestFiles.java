package io.github.tjkdev1.customquesting.pack;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Spike stand-in for the quest index: the text of every JSON file under data/<namespace>/customquesting/, keyed by
// file id. A data pack load replaces all of it. Milestone 1 replaces this class with the quest loader. See
// docs/DESIGN.md#reloading.
public final class QuestFiles extends SimplePreparableReloadListener<Map<ResourceLocation, String>> {
    private static final Logger LOGGER = LoggerFactory.getLogger(QuestFiles.class);
    private static final String DIRECTORY = CustomQuesting.MOD_ID;
    private static final String EXTENSION = ".json";

    private final Path folder;
    private Map<ResourceLocation, String> files = Map.of();

    public QuestFiles(Path configDirectory) {
        this.folder = QuestPackSource.folder(configDirectory);
    }

    public Path folder() {
        return folder;
    }

    public Map<ResourceLocation, String> files() {
        return files;
    }

    @Override
    protected Map<ResourceLocation, String> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, String> texts = new HashMap<>();
        resources
                .listResources(DIRECTORY, id -> id.getPath().endsWith(EXTENSION))
                .forEach((id, resource) -> read(id, resource::open).ifPresent(text -> texts.put(id, text)));
        return Map.copyOf(texts);
    }

    @Override
    protected void apply(Map<ResourceLocation, String> loaded, ResourceManager resources, ProfilerFiller profiler) {
        files = loaded;
    }

    private static Optional<String> read(ResourceLocation id, IoSupplier<InputStream> resource) {
        try (InputStream stream = resource.get()) {
            return Optional.of(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            LOGGER.warn("Skipped {}: {}", id, e.getMessage());
            return Optional.empty();
        }
    }
}
