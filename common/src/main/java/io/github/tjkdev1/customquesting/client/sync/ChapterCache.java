package io.github.tjkdev1.customquesting.client.sync;

import io.github.tjkdev1.customquesting.network.PublicChapter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Public parts of chapters on disk, one folder per server, one file per hash. A file whose text doesn't hash to its
// name reads as missing, so a write cut short is fetched again under the next manifest.
public final class ChapterCache {
    private static final Logger LOGGER = LoggerFactory.getLogger(ChapterCache.class);
    private static final HexFormat HEX = HexFormat.of();

    private final Path folder;

    // The folder is named by the hash of the server's identity, which can hold characters a file name can't.
    public ChapterCache(Path root, String server) {
        this.folder = root.resolve(HEX.toHexDigits(PublicChapter.hash(server)));
    }

    public Optional<String> read(long hash) {
        String quests;
        try {
            quests = Files.readString(file(hash));
        } catch (NoSuchFileException e) {
            return Optional.empty();
        } catch (IOException e) {
            LOGGER.warn("Can't read cached chapter {}: {}", file(hash), e.getMessage());
            return Optional.empty();
        }
        return PublicChapter.hash(quests) == hash ? Optional.of(quests) : Optional.empty();
    }

    public void write(long hash, String quests) {
        try {
            Files.createDirectories(folder);
            Files.writeString(file(hash), quests);
        } catch (IOException e) {
            LOGGER.warn("Can't cache chapter {}: {}", file(hash), e.getMessage());
        }
    }

    // Deletes the server's files for every hash its manifest no longer lists, so the folder holds one file per chapter.
    public void retain(Collection<Long> hashes) {
        Set<String> kept = new HashSet<>();
        hashes.forEach(hash -> kept.add(file(hash).getFileName().toString()));
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                if (!kept.contains(file.getFileName().toString())) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (NoSuchFileException e) {
            // Nothing cached for this server yet.
        } catch (IOException e) {
            LOGGER.warn("Can't remove old chapters from {}: {}", folder, e.getMessage());
        }
    }

    private Path file(long hash) {
        return folder.resolve(HEX.toHexDigits(hash) + ".json");
    }
}
