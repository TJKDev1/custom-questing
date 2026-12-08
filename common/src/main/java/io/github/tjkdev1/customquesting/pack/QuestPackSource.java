package io.github.tjkdev1.customquesting.pack;

import io.github.tjkdev1.customquesting.CustomQuesting;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.world.flag.FeatureFlagSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Adds config/customquesting/pack/ to a data pack or resource pack repository. The pack is required, so
// PackRepository adds it back every time it rebuilds its selection, whatever level.dat, options.txt or a pack screen
// selected. See docs/DESIGN.md#where-quest-data-lives.
public final class QuestPackSource implements RepositorySource {
    public static final String PACK_ID = "customquesting/pack";

    private static final Logger LOGGER = LoggerFactory.getLogger(QuestPackSource.class);
    private static final PackLocationInfo LOCATION = new PackLocationInfo(
            PACK_ID, Component.translatable("customquesting.screen.pack.title"), PackSource.DEFAULT, Optional.empty());
    // Built here instead of read from a pack.mcmeta, so the folder needs no metadata file and is never reported as
    // made for another version. NeoForge deprecates this constructor in favor of one with isHidden, which vanilla
    // doesn't have.
    private static final Pack.Metadata METADATA = new Pack.Metadata(
            Component.translatable("customquesting.screen.pack.description"),
            PackCompatibility.COMPATIBLE,
            FeatureFlagSet.of(),
            List.of());
    // Top, so files in the folder override the same files shipped in mod jars.
    private static final PackSelectionConfig SELECTION = new PackSelectionConfig(true, Pack.Position.TOP, false);

    private final Path folder;

    public QuestPackSource(Path configDirectory) {
        this.folder = folder(configDirectory);
    }

    // For Fabric's PackRepositoryMixin. The set stays mutable because Fabric API's CreateWorldScreenMixin adds to the
    // repository's set after the constructor.
    public static Set<RepositorySource> appendTo(Set<RepositorySource> sources, Path configDirectory) {
        Set<RepositorySource> result = new LinkedHashSet<>(sources);
        result.add(new QuestPackSource(configDirectory));
        return result;
    }

    public static Path folder(Path configDirectory) {
        return configDirectory.resolve(CustomQuesting.MOD_ID).resolve("pack");
    }

    @Override
    public void loadPacks(Consumer<Pack> packs) {
        try {
            FileUtil.createDirectoriesSafe(folder);
        } catch (IOException e) {
            LOGGER.error("Can't create {}, so quests, lang files and images in it won't load", folder, e);
            return;
        }
        packs.accept(new Pack(LOCATION, new PathPackResources.PathResourcesSupplier(folder), METADATA, SELECTION));
    }
}
