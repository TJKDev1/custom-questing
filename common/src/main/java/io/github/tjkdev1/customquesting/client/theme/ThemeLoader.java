package io.github.tjkdev1.customquesting.client.theme;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JavaOps;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Every pack's copy of a theme file applies over the copies below it, and every theme applies over the default
// theme, so a file sets only the values it changes. A copy that breaks the result is skipped with a warning.
public final class ThemeLoader extends SimplePreparableReloadListener<Map<ResourceLocation, Theme>> {
    public static final ThemeLoader INSTANCE = new ThemeLoader();
    public static final ResourceLocation DEFAULT =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "default");

    private static final FileToIdConverter FILES = FileToIdConverter.json("customquesting/theme");
    private static final Logger LOGGER = LoggerFactory.getLogger(ThemeLoader.class);

    private Map<ResourceLocation, Theme> themes = Map.of();

    ThemeLoader() {}

    // A book naming a theme no pack ships gets the default theme.
    public Theme find(ResourceLocation id) {
        Theme theme = themes.get(id);
        if (theme == null) {
            theme = themes.get(DEFAULT);
        }
        if (theme == null) {
            throw new IllegalStateException("Read a theme before the first client resource reload");
        }
        return theme;
    }

    @Override
    protected Map<ResourceLocation, Theme> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<ResourceLocation, List<Resource>> stacks = FILES.listMatchingResourceStacks(resources);
        ResourceLocation defaultFile = FILES.idToFile(DEFAULT);
        Loaded base = merge(defaultFile, stacks.getOrDefault(defaultFile, List.of()), null);
        if (base == null) {
            throw new IllegalStateException("No pack has a valid " + defaultFile + ", not even the mod's own");
        }
        var loaded = new HashMap<ResourceLocation, Theme>();
        loaded.put(DEFAULT, base.theme());
        stacks.forEach((file, stack) -> {
            if (!file.equals(defaultFile)) {
                Loaded theme = merge(file, stack, base);
                if (theme == null) {
                    throw new IllegalStateException("Merging over the default theme gave no theme for " + file);
                }
                loaded.put(FILES.fileToId(file), theme.theme());
            }
        });
        return loaded;
    }

    @Override
    protected void apply(Map<ResourceLocation, Theme> loaded, ResourceManager resources, ProfilerFiller profiler) {
        themes = Map.copyOf(loaded);
    }

    private static @Nullable Loaded merge(ResourceLocation file, List<Resource> stack, @Nullable Loaded base) {
        Loaded merged = base;
        for (Resource resource : stack) {
            Optional<Dynamic<Object>> json = read(file, resource);
            if (json.isEmpty()) {
                continue;
            }
            Dynamic<Object> combined = merged == null ? json.get() : overlay(merged.json(), json.get());
            DataResult<Theme> theme = Theme.CODEC.parse(combined);
            Optional<DataResult.Error<Theme>> error = theme.error();
            if (error.isPresent()) {
                LOGGER.warn(
                        "Skipped {} in pack {}: {}",
                        file,
                        resource.sourcePackId(),
                        error.get().message());
                continue;
            }
            merged = new Loaded(combined, theme.getOrThrow());
        }
        return merged;
    }

    // Converted to plain Java values right away: common doesn't depend on Gson. See docs/CODE_STYLE.md#boundaries.
    private static Optional<Dynamic<Object>> read(ResourceLocation file, Resource resource) {
        try (Reader reader = resource.openAsReader()) {
            return Optional.of(new Dynamic<>(JsonOps.INSTANCE, GsonHelper.parse(reader)).convert(JavaOps.INSTANCE));
        } catch (IOException | RuntimeException e) {
            // The RuntimeException is Gson's JsonParseException, for a file that isn't a JSON object.
            LOGGER.warn("Skipped {} in pack {}: {}", file, resource.sourcePackId(), e.getMessage());
        }
        return Optional.empty();
    }

    // Objects merge key by key; any other value replaces the one below it.
    static Dynamic<Object> overlay(Dynamic<Object> below, Dynamic<Object> above) {
        Optional<Map<Dynamic<Object>, Dynamic<Object>>> entries =
                above.getMapValues().result();
        if (entries.isEmpty() || below.getMapValues().isError()) {
            return above;
        }
        Dynamic<Object> result = below;
        for (Map.Entry<Dynamic<Object>, Dynamic<Object>> entry : entries.get().entrySet()) {
            String key = entry.getKey().asString().getOrThrow();
            Dynamic<Object> value = entry.getValue();
            result = result.set(
                    key,
                    result.get(key).result().map(old -> overlay(old, value)).orElse(value));
        }
        return result;
    }

    private record Loaded(Dynamic<Object> json, Theme theme) {}
}
