package io.github.tjkdev1.customquesting.client.theme;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JavaOps;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Every pack's copy of a theme file applies over the copies below it, and every theme applies over the default
// theme, so a file sets only the values it changes. A copy that breaks the result is skipped with a warning.
public final class ThemeLoader extends SimplePreparableReloadListener<Map<ResourceLocation, Theme>> {
    public static final ThemeLoader INSTANCE = new ThemeLoader();
    public static final ResourceLocation DEFAULT =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "default");

    private static final FileToIdConverter FILES = FileToIdConverter.json("customquesting/theme");
    private static final FileToIdConverter FONTS = FileToIdConverter.json("font");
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
        // The jar's copy is the base even though the mod's pack lists it too: a pack's filter can hide that one.
        Loaded base = merge(defaultFile, stacks.getOrDefault(defaultFile, List.of()), readModDefault(defaultFile));
        var loaded = new HashMap<ResourceLocation, Theme>();
        loaded.put(DEFAULT, base.theme());
        stacks.forEach((file, stack) -> {
            if (!file.equals(defaultFile)) {
                loaded.put(FILES.fileToId(file), merge(file, stack, base).theme());
            }
        });
        loaded.replaceAll((id, theme) -> withShippedFont(id, theme, resources));
        return loaded;
    }

    @Override
    protected void apply(Map<ResourceLocation, Theme> loaded, ResourceManager resources, ProfilerFiller profiler) {
        themes = Map.copyOf(loaded);
        LOGGER.info("Loaded {} themes", themes.size());
    }

    // Vanilla draws a font id that no pack ships with its missing font, a box for every glyph. The default font needs
    // no
    // check: FontManager fails the whole reload without it.
    private static Theme withShippedFont(ResourceLocation id, Theme theme, ResourceManager resources) {
        ResourceLocation file = FONTS.idToFile(theme.font());
        if (theme.font().equals(Style.DEFAULT_FONT)
                || resources.getResource(file).isPresent()) {
            return theme;
        }
        LOGGER.warn(
                "Theme {} uses font {}, but no pack ships {}. Using {}", id, theme.font(), file, Style.DEFAULT_FONT);
        return new Theme(theme.panel(), theme.states(), Style.DEFAULT_FONT, theme.sounds(), theme.lines());
    }

    private static Loaded merge(ResourceLocation file, List<Resource> stack, Loaded base) {
        Loaded merged = base;
        for (Resource resource : stack) {
            Optional<Dynamic<Object>> json = read(file, resource);
            if (json.isEmpty()) {
                continue;
            }
            Dynamic<Object> combined = overlay(merged.json(), json.get());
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
            return Optional.of(parse(reader));
        } catch (IOException | RuntimeException e) {
            // The RuntimeException is Gson's JsonParseException, for a file that isn't a JSON object.
            LOGGER.warn("Skipped {} in pack {}: {}", file, resource.sourcePackId(), e.getMessage());
        }
        return Optional.empty();
    }

    private static Loaded readModDefault(ResourceLocation file) {
        String path = "/assets/" + file.getNamespace() + "/" + file.getPath();
        InputStream stream = ThemeLoader.class.getResourceAsStream(path);
        if (stream == null) {
            throw new IllegalStateException("The mod's jar has no " + path);
        }
        try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            Dynamic<Object> json = parse(reader);
            return new Loaded(json, Theme.CODEC.parse(json).getOrThrow());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Dynamic<Object> parse(Reader reader) {
        return new Dynamic<>(JsonOps.INSTANCE, GsonHelper.parse(reader)).convert(JavaOps.INSTANCE);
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
