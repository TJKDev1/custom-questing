package io.github.tjkdev1.customquesting.pack;

import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.quest.ScaleFixture;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;

// The scale fixture in a quest folder, loaded as a data pack load would with the folder as the only pack.
final class ScalePack {
    private ScalePack() {}

    // Copies the fixture into config/customquesting/pack/ under the working directory, replacing an earlier copy. The
    // copies keep the fixture's modification times, so the loader doesn't take them for recently written files.
    static Path copyFixture() {
        Path fixture = Path.of(System.getProperty("customquesting.scaleFixture"));
        Path config = Path.of("config").toAbsolutePath();
        Path folder = QuestPackSource.folder(config);
        try {
            if (Files.exists(config)) {
                try (Stream<Path> old = Files.walk(config)) {
                    for (Path path : old.sorted(Comparator.reverseOrder()).toList()) {
                        Files.delete(path);
                    }
                }
            }
            try (Stream<Path> files = Files.walk(fixture)) {
                for (Path file : files.toList()) {
                    Path target = folder.resolve(fixture.relativize(file).toString());
                    if (Files.isDirectory(file)) {
                        Files.createDirectories(target);
                    } else {
                        Files.copy(file, target, StandardCopyOption.COPY_ATTRIBUTES);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return config;
    }

    static QuestLoader load(Path config) {
        QuestLoader loader = new QuestLoader(config, ScaleFixture.TASK_TYPES, ScaleFixture.REWARD_TYPES);
        PathPackResources pack = new PathPackResources(
                new PackLocationInfo(
                        QuestPackSource.PACK_ID, Component.literal("scale"), PackSource.DEFAULT, Optional.empty()),
                loader.folder());
        try (CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(pack))) {
            loader.apply(loader.prepare(
                    resources,
                    HolderLookup.Provider.create(Stream.empty()).createSerializationContext(JsonOps.INSTANCE)));
        }
        if (loader.index().size() != ScaleFixture.QUESTS || !loader.errors().isEmpty()) {
            throw new IllegalStateException("Loaded " + loader.index().size() + " of " + ScaleFixture.QUESTS
                    + " quests with " + loader.errors().size() + " errors");
        }
        return loader;
    }
}
