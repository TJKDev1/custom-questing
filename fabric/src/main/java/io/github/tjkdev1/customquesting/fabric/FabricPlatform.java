package io.github.tjkdev1.customquesting.fabric;

import io.github.tjkdev1.customquesting.platform.Platform;
import java.util.Map;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.ModMetadata;

public final class FabricPlatform implements Platform {
    @Override
    public String loaderName() {
        return "Fabric";
    }

    @Override
    public Map<String, String> modVersions() {
        return FabricLoader.getInstance().getAllMods().stream()
                .map(ModContainer::getMetadata)
                .collect(Collectors.toUnmodifiableMap(
                        ModMetadata::getId, mod -> mod.getVersion().getFriendlyString()));
    }

    // Version.parse throws only for an empty string.
    @Override
    public int compareVersions(String first, String second) {
        try {
            return Version.parse(first).compareTo(Version.parse(second));
        } catch (VersionParsingException e) {
            throw new IllegalArgumentException("Can't compare versions " + first + " and " + second, e);
        }
    }
}
