package io.github.tjkdev1.customquesting.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.mojang.datafixers.util.Either;
import com.mojang.datafixers.util.Unit;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.network.ChapterManifest;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.task.TaskShape;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class QuestLoaderTest {
    // The files here name no registry entry. QuestReloadGameTests loads files that do, with the game's registries.
    private static final HolderLookup.Provider NO_LOOKUP = HolderLookup.Provider.create(Stream.empty());
    static final RegistryOps<?> NO_REGISTRIES = NO_LOOKUP.createSerializationContext(JsonOps.INSTANCE);

    private static final String CHAPTER = "{\"format\":1,\"title\":\"Chapter\"}";
    private static final TypeRegistry<TaskType<?>> TASK_TYPES = new TypeRegistry<>();

    static {
        TASK_TYPES.register(new TaskType<>(
                ResourceLocation.fromNamespaceAndPath("customquesting", "experimental"),
                MapCodec.unit(Unit.INSTANCE),
                new TaskShape.Manual<>(),
                true,
                List.of()));
    }

    @TempDir
    Path root;

    // The quest folder sits between a lower pack, such as a mod jar, and a higher data pack, as on a server.
    private Path lower;
    private Path folder;
    private Path higher;
    private QuestLoader loader;
    private Failure failure = Failure.NONE;

    private enum Failure {
        NONE,
        OPEN,
        READ
    }

    @BeforeEach
    void createPacks() {
        lower = root.resolve("lower");
        higher = root.resolve("higher");
        loader = newLoader();
        folder = loader.folder();
    }

    private QuestLoader newLoader() {
        return new QuestLoader(root.resolve("config"), TASK_TYPES, new TypeRegistry<RewardType<?>>());
    }

    @Test
    void loadDecodesBookChapterAndQuestFilesUnderCustomquestingOnly() throws IOException {
        write(folder, "examplepack/customquesting/book/main.json", "{\"format\":1}");
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(folder, "examplepack/customquesting/quest/start/iron.json", "{\"title\":\"Iron\"}");
        write(folder, "examplepack/customquesting/notes.json", "{}");
        write(folder, "examplepack/customquesting/quest/start/notes.txt", "not json");
        write(folder, "examplepack/recipe/iron.json", "{}");
        write(lower, "othermod/customquesting/chapter/start.json", CHAPTER);
        write(lower, "othermod/customquesting/quest/start/gold.json", "{\"title\":\"Gold\"}");
        load(loader);
        assertEquals(Map.of(id("examplepack", "start/iron"), "Iron", id("othermod", "start/gold"), "Gold"), titles());
        assertEquals(
                List.of(id("examplepack", "start"), id("othermod", "start")),
                loader.index().chaptersOf(id("examplepack", "main")));
        assertEquals(Map.of(), loader.errors());
    }

    @Test
    void ownerIsTheRegistryLookupUnderTheLoadsDelegates() {
        HolderLookup.RegistryLookup<Object> registry = new MappedRegistry<>(
                        ResourceKey.createRegistryKey(id("examplepack", "things")), Lifecycle.stable())
                .asLookup();
        HolderLookup.RegistryLookup.Delegate<Object> tagAdding = () -> registry;
        HolderLookup.RegistryLookup.Delegate<Object> dispatched = () -> tagAdding;
        assertSame(registry, QuestLoader.owner(dispatched));
        assertSame(registry, QuestLoader.owner(registry));
    }

    @Test
    void loadGivesAPackWithoutABookFileTheDefaultBook() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        load(loader);
        assertEquals(List.of(id("examplepack", "start")), loader.index().chaptersOf(id("customquesting", "default")));
    }

    @Test
    void loadKeepsTheTopmostCopyOfEachFile() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(lower, "examplepack/customquesting/quest/start/shipped.json", "{\"title\":\"lower\"}");
        write(folder, "examplepack/customquesting/quest/start/shipped.json", "{\"title\":\"folder\"}");
        write(folder, "examplepack/customquesting/quest/start/overridden.json", "{\"title\":\"folder\"}");
        write(higher, "examplepack/customquesting/quest/start/overridden.json", "{\"title\":\"higher\"}");
        load(loader);
        assertEquals(
                Map.of(
                        id("examplepack", "start/shipped"), "folder",
                        id("examplepack", "start/overridden"), "higher"),
                titles());
    }

    @Test
    void loadSkipsEachBadFileWithItsPathAndReason() throws IOException {
        write(folder, "examplepack/customquesting/book/newer.json", "{\"format\":99}");
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(folder, "examplepack/customquesting/quest/start/untitled.json", "{}");
        write(folder, "examplepack/customquesting/quest/start/broken.json", "{\"title\":");
        write(folder, "examplepack/customquesting/quest/start/good.json", "{\"title\":\"Good\"}");
        write(folder, "examplepack/customquesting/quest/elsewhere/lost.json", "{\"title\":\"Lost\"}");
        load(loader);

        assertEquals(Map.of(id("examplepack", "start/good"), "Good"), titles());
        Map<ResourceLocation, DecodeError.Reason> reasons = new HashMap<>();
        loader.errors().forEach((file, error) -> reasons.put(file, error.reason()));
        assertEquals(
                Map.of(
                        file("book/newer"), DecodeError.Reason.NEWER_FORMAT,
                        file("quest/start/untitled"), DecodeError.Reason.MISSING_FIELD,
                        file("quest/start/broken"), DecodeError.Reason.INVALID_VALUE),
                reasons);
        assertEquals(
                "/title",
                Objects.requireNonNull(loader.errors().get(file("quest/start/untitled")))
                        .path());
        assertEquals(
                Set.of(id("examplepack", "start/untitled"), id("examplepack", "start/broken")),
                Set.copyOf(loader.index().skipped(id("examplepack", "start")).stream()
                        .map(QuestIndex.Skipped::quest)
                        .toList()));
        assertEquals(
                DecodeError.Reason.UNKNOWN_CHAPTER,
                loader.index()
                        .skipped(id("examplepack", "elsewhere"))
                        .getFirst()
                        .error()
                        .reason());
    }

    @Test
    void skippedQuestKeepsItsPositionForTheErrorNode() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        Path placed = write(folder, "examplepack/customquesting/quest/start/placed.json", "{\"position\":[3,4]}");
        write(folder, "examplepack/customquesting/quest/start/unplaced.json", "{}");
        write(folder, "examplepack/customquesting/quest/start/misplaced.json", "{\"position\":[3]}");
        load(loader);

        Map<ResourceLocation, Optional<Quest.Position>> positions = new HashMap<>();
        for (QuestIndex.Skipped skipped : loader.index().skipped(id("examplepack", "start"))) {
            positions.put(skipped.quest(), Optional.ofNullable(skipped.position()));
        }
        assertEquals(
                Map.of(
                        id("examplepack", "start/placed"), Optional.of(new Quest.Position(3, 4)),
                        id("examplepack", "start/unplaced"), Optional.of(Quest.Position.ORIGIN),
                        id("examplepack", "start/misplaced"), Optional.empty()),
                positions);

        modify(placed, "{\"title\":\"Placed\"}");
        loader.reloadChanged();
        assertEquals(
                Set.of(id("examplepack", "start/unplaced"), id("examplepack", "start/misplaced")),
                Set.copyOf(loader.index().skipped(id("examplepack", "start")).stream()
                        .map(QuestIndex.Skipped::quest)
                        .toList()));
    }

    @Test
    void reloadDecodesQuestsAgainWhenTheirBooksExperimentalFlagChanges() throws IOException {
        Path book = write(folder, "examplepack/customquesting/book/main.json", "{\"format\":1}");
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(
                folder,
                "examplepack/customquesting/quest/start/new.json",
                "{\"title\":\"New\",\"tasks\":[{\"id\":\"a\",\"type\":\"customquesting:experimental\"}]}");
        load(loader);
        assertEquals(
                DecodeError.Reason.EXPERIMENTAL_TYPE,
                Objects.requireNonNull(loader.errors().get(file("quest/start/new")))
                        .reason());

        modify(book, "{\"format\":1,\"experimental\":true}");
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());
        assertEquals(Map.of(id("examplepack", "start/new"), "New"), titles());
        assertEquals(Map.of(), loader.errors());
    }

    @Test
    void reloadAppliesChangedAddedAndDeletedFilesAsAFullLoadWould() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        Path changed = write(folder, "examplepack/customquesting/quest/start/changed.json", "{\"title\":\"1\"}");
        Path deleted = write(folder, "examplepack/customquesting/quest/start/deleted.json", "{\"title\":\"D\"}");
        write(folder, "examplepack/customquesting/quest/start/unchanged.json", "{\"title\":\"U\"}");
        load(loader);

        modify(changed, "{\"title\":\"2\"}");
        write(folder, "examplepack/customquesting/quest/start/added.json", "{}");
        Files.delete(deleted);
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());

        assertEquals(
                Map.of(id("examplepack", "start/changed"), "2", id("examplepack", "start/unchanged"), "U"), titles());
        assertEquals(Set.of(file("quest/start/added")), loader.errors().keySet());
        assertMatchesAFreshLoad();
    }

    @Test
    void reloadReportsOnlyTheChaptersOfChangedFiles() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(folder, "examplepack/customquesting/chapter/later.json", CHAPTER);
        Path edited = write(folder, "examplepack/customquesting/quest/start/edited.json", "{\"title\":\"1\"}");
        write(folder, "examplepack/customquesting/quest/later/kept.json", "{\"title\":\"K\"}");
        load(loader);
        Quest kept = questAt("later/kept");

        modify(edited, "{\"title\":\"2\"}");
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());
        assertEquals("2", questAt("start/edited").title().toComponent().getString());
        assertSame(kept, questAt("later/kept"));
    }

    @Test
    void reloadWarnsOnceAboutANewLinkProblemInAnUnchangedChapter() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(folder, "examplepack/customquesting/chapter/later.json", CHAPTER);
        Path deleted = write(folder, "examplepack/customquesting/quest/start/deleted.json", "{\"title\":\"D\"}");
        write(
                folder,
                "examplepack/customquesting/quest/later/dependent.json",
                "{\"title\":\"T\",\"dependencies\":[\"examplepack:start/deleted\"]}");
        load(loader);

        Files.delete(deleted);
        String problem = "WARN Linked " + file("quest/later/dependent")
                + " with problems: #/dependencies/0 unknown_dependency examplepack:start/deleted";
        assertEquals(List.of(problem), warnings(logs(loader::reloadChanged)));
        assertEquals(List.of(), warnings(logs(loader::reloadChanged)));
    }

    @Test
    void loadWarnsAboutEachProblemAndCountsTheFilesWithErrors() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        Path good = write(folder, "examplepack/customquesting/quest/start/good.json", "{\"title\":\"Good\"}");
        write(folder, "examplepack/customquesting/quest/start/untitled.json", "{}");
        write(
                folder,
                "examplepack/customquesting/quest/start/needs.json",
                "{\"title\":\"N\",\"dependencies\":[\"examplepack:start/missing\"]}");
        write(folder, "examplepack/customquesting/quest/elsewhere/lost.json", "{\"title\":\"Lost\"}");

        List<String> loadLogs = logs(() -> load(loader));

        String linked = "WARN Linked " + file("quest/start/needs")
                + " with problems: #/dependencies/0 unknown_dependency examplepack:start/missing";
        assertEquals(
                Set.of(
                        "WARN Skipped " + file("quest/start/untitled") + "#/title",
                        "WARN Skipped " + file("quest/elsewhere/lost") + "# unknown_chapter examplepack:elsewhere",
                        linked),
                Set.copyOf(warnings(loadLogs).stream()
                        .map(line -> line.contains("missing_field") ? line.substring(0, line.indexOf(' ', 13)) : line)
                        .toList()));
        assertEquals(List.of("INFO Loaded 2 quests in 1 chapters in ? ms. Files with errors: 3"), infos(loadLogs));

        modify(good, "{\"title\":\"Better\"}");
        List<String> reloadLogs = logs(loader::reloadChanged);
        assertEquals(List.of(linked), warnings(reloadLogs));
        assertEquals(List.of("INFO Loaded 2 quests in 1 chapters in ? ms. Files with errors: 3"), infos(reloadLogs));
    }

    @Test
    void loadMovesAChapterOfAnotherBookIntoTheBookAndReportsItAndTheSecondBook() throws IOException {
        write(folder, "examplepack/customquesting/book/main.json", "{\"format\":1}");
        write(folder, "examplepack/customquesting/book/second.json", "{\"format\":1}");
        write(
                folder,
                "othermod/customquesting/chapter/guide.json",
                "{\"format\":1,\"title\":\"Guide\",\"book\":\"othermod:guide\"}");
        write(folder, "othermod/customquesting/quest/guide/read.json", "{\"title\":\"Read\"}");

        List<String> loadLogs = logs(() -> load(loader));

        assertEquals(List.of(id("othermod", "guide")), loader.index().chaptersOf(id("examplepack", "main")));
        assertEquals(
                Set.of(
                        "WARN Skipped " + file("book/second") + "# extra_book examplepack:main",
                        "WARN Moved othermod:customquesting/chapter/guide.json#/book other_book othermod:guide"),
                Set.copyOf(warnings(loadLogs)));
        assertEquals(List.of("INFO Loaded 1 quests in 1 chapters in ? ms. Files with errors: 2"), infos(loadLogs));
        assertEquals(
                Set.of(
                        new ChapterManifest.Problem(
                                id("examplepack", "second"),
                                null,
                                new DecodeError("", DecodeError.Reason.EXTRA_BOOK, "examplepack:main")),
                        new ChapterManifest.Problem(
                                id("othermod", "guide"),
                                null,
                                new DecodeError("/book", DecodeError.Reason.OTHER_BOOK, "othermod:guide"))),
                Set.copyOf(loader.sync().manifest(true).problems()));
        assertEquals(List.of(), loader.sync().manifest(false).problems());
        assertEquals(List.of(), warnings(logs(loader::reloadChanged)));
    }

    @Test
    void loadWithoutProblemsLogsOnlyTheCounts() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(folder, "examplepack/customquesting/quest/start/iron.json", "{\"title\":\"Iron\"}");

        List<String> loadLogs = logs(() -> load(loader));

        assertEquals(List.of(), warnings(loadLogs));
        assertEquals(List.of("INFO Loaded 1 quests in 1 chapters in ? ms"), infos(loadLogs));
    }

    @Test
    void reloadDecodesQuestsAgainWhenTheirChapterMovesToABookWithAnotherFlag() throws IOException {
        write(folder, "examplepack/customquesting/book/main.json", "{\"format\":1}");
        write(folder, "examplepack/customquesting/book/lab.json", "{\"format\":1,\"experimental\":true}");
        Path chapter = write(
                folder,
                "examplepack/customquesting/chapter/start.json",
                "{\"format\":1,\"title\":\"Chapter\",\"book\":\"examplepack:main\"}");
        write(
                folder,
                "examplepack/customquesting/quest/start/new.json",
                "{\"title\":\"New\",\"tasks\":[{\"id\":\"a\",\"type\":\"customquesting:experimental\"}]}");
        load(loader);
        assertEquals(Set.of(file("quest/start/new")), loader.errors().keySet());

        modify(chapter, "{\"format\":1,\"title\":\"Chapter\",\"book\":\"examplepack:lab\"}");
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());
        assertEquals(Map.of(id("examplepack", "start/new"), "New"), titles());
        assertEquals(Map.of(), loader.errors());

        modify(chapter, "{\"format\":1,\"title\":\"Chapter\",\"book\":\"examplepack:main\"}");
        loader.reloadChanged();
        assertEquals(Map.of(), titles());
        assertEquals(
                DecodeError.Reason.EXPERIMENTAL_TYPE,
                Objects.requireNonNull(loader.errors().get(file("quest/start/new")))
                        .reason());
    }

    @Test
    void reloadWithoutChangesToOlderFilesReadsNothing() throws IOException {
        FileTime hourAgo = FileTime.from(Instant.now().minus(Duration.ofHours(1)));
        Files.setLastModifiedTime(write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER), hourAgo);
        Files.setLastModifiedTime(
                write(folder, "examplepack/customquesting/quest/start/iron.json", "{\"title\":\"Iron\"}"), hourAgo);
        load(loader);
        Quest iron = questAt("start/iron");

        assertEquals(Set.of(), loader.reloadChanged());
        assertSame(iron, questAt("start/iron"));
    }

    @Test
    void reloadKeepsHigherPacksOnTopAndFallsBackToLowerPacks() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(higher, "examplepack/customquesting/quest/start/overridden.json", "{\"title\":\"higher\"}");
        Path overridden =
                write(folder, "examplepack/customquesting/quest/start/overridden.json", "{\"title\":\"folder\"}");
        write(lower, "examplepack/customquesting/quest/start/shipped.json", "{\"title\":\"lower\"}");
        Path shipped = write(folder, "examplepack/customquesting/quest/start/shipped.json", "{\"title\":\"folder\"}");
        load(loader);
        assertEquals("folder", titles().get(id("examplepack", "start/shipped")));

        modify(overridden, "{\"title\":\"folder, changed\"}");
        Files.delete(shipped);
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());

        assertEquals(
                Map.of(
                        id("examplepack", "start/overridden"), "higher",
                        id("examplepack", "start/shipped"), "lower"),
                titles());
    }

    @Test
    void reloadFindsAFileRewrittenWithTheSameTimeAndSize() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        Path file = write(folder, "examplepack/customquesting/quest/start/iron.json", "{\"title\":\"1\"}");
        load(loader);

        FileTime time = Files.getLastModifiedTime(file);
        Files.writeString(file, "{\"title\":\"2\"}");
        Files.setLastModifiedTime(file, time);
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());
        assertEquals(Map.of(id("examplepack", "start/iron"), "2"), titles());
    }

    @Test
    void reloadFindsAnOlderFileRewrittenWithTheSameTime() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        Path file = write(folder, "examplepack/customquesting/quest/start/iron.json", "{\"title\":\"1\"}");
        FileTime hourAgo = FileTime.from(Instant.now().minus(Duration.ofHours(1)));
        Files.setLastModifiedTime(file, hourAgo);
        load(loader);

        Files.writeString(file, "{\"title\":\"10\"}");
        Files.setLastModifiedTime(file, hourAgo);
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());
        assertEquals(Map.of(id("examplepack", "start/iron"), "10"), titles());
    }

    @Test
    void reloadAppliesAHigherPacksFilterAsAFullLoadWould() throws IOException {
        Files.createDirectories(higher);
        Files.writeString(
                higher.resolve("pack.mcmeta"),
                "{\"filter\":{\"block\":[{\"namespace\":\"examplepack\",\"path\":\"customquesting/quest/start/hidden.*\"}]}}");
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(lower, "examplepack/customquesting/quest/start/hidden.json", "{\"title\":\"lower\"}");
        Path hidden = write(folder, "examplepack/customquesting/quest/start/hidden.json", "{\"title\":\"folder\"}");
        Path shown = write(folder, "examplepack/customquesting/quest/start/shown.json", "{\"title\":\"1\"}");
        load(loader);
        assertEquals(Map.of(id("examplepack", "start/shown"), "1"), titles());

        modify(hidden, "{\"title\":\"folder, changed\"}");
        modify(shown, "{\"title\":\"2\"}");
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());

        assertEquals(Map.of(id("examplepack", "start/shown"), "2"), titles());
        assertMatchesAFreshLoad();
    }

    @Test
    void reloadSkipsFilesWhosePathIsNotAResourceLocation() throws IOException {
        load(loader);
        write(folder, "examplepack/customquesting/quest/start/Iron.json", "{}");
        assertEquals(Set.of(), loader.reloadChanged());
        assertEquals(Map.of(), titles());
    }

    @ParameterizedTest
    @EnumSource(
            value = Failure.class,
            names = {"OPEN", "READ"})
    void reloadReportsAFileItCantReadAndReadsItAgainNextTime(Failure failing) throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        Path iron = write(folder, "examplepack/customquesting/quest/start/iron.json", "{\"title\":\"1\"}");
        load(loader);

        modify(iron, "{\"title\":\"2\"}");
        failure = failing;
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());
        assertEquals(Map.of(), titles());
        assertEquals(
                new DecodeError("", DecodeError.Reason.INVALID_VALUE, "locked"),
                loader.errors().get(file("quest/start/iron")));

        failure = Failure.NONE;
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());
        assertEquals(Map.of(id("examplepack", "start/iron"), "2"), titles());
        assertEquals(Map.of(), loader.errors());
    }

    @Test
    void reloadReadsAFileTheLoadCouldntRead() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(folder, "examplepack/customquesting/quest/start/iron.json", "{\"title\":\"1\"}");
        failure = Failure.OPEN;
        load(loader);
        assertEquals(Map.of(), titles());
        assertEquals(
                new DecodeError("", DecodeError.Reason.INVALID_VALUE, "locked"),
                loader.errors().get(file("quest/start/iron")));

        failure = Failure.NONE;
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());
        assertEquals(Map.of(id("examplepack", "start/iron"), "1"), titles());
    }

    @Test
    void reloadDoesNotReadAFileWithBrokenJsonAgain() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        Path broken = write(folder, "examplepack/customquesting/quest/start/broken.json", "{\"title\":\"1\"}");
        load(loader);

        modify(broken, "{\"title\":");
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());
        assertEquals(Set.of(file("quest/start/broken")), loader.errors().keySet());
        assertEquals(Set.of(), loader.reloadChanged());
    }

    @Test
    void reloadRemovesTheErrorOfAFileDeletedAfterItCouldntBeRead() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        Path iron = write(folder, "examplepack/customquesting/quest/start/iron.json", "{\"title\":\"1\"}");
        load(loader);

        modify(iron, "{\"title\":\"2\"}");
        failure = Failure.READ;
        loader.reloadChanged();
        failure = Failure.NONE;
        Files.delete(iron);
        assertEquals(Set.of(id("examplepack", "start")), loader.reloadChanged());
        assertEquals(Map.of(), loader.errors());
    }

    @Test
    void reloadWithoutChangesReadsNothing() throws IOException {
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        write(folder, "examplepack/customquesting/quest/start/iron.json", "{\"title\":\"Iron\"}");
        load(loader);
        assertEquals(Set.of(), loader.reloadChanged());
        assertEquals(Map.of(id("examplepack", "start/iron"), "Iron"), titles());
    }

    @Test
    void reloadWithoutAFolderReadsNothing() {
        assertEquals(Set.of(), loader.reloadChanged());
    }

    @Test
    void folderFileIsTheBookChapterOrQuestFileInThePackFolder() {
        assertEquals(
                Optional.of(folder.resolve("data/examplepack/customquesting/quest/start/iron.json")),
                loader.folderFile(file("quest/start/iron")));
        assertEquals(
                Optional.of(folder.resolve("data/examplepack/customquesting/book/main.json")),
                loader.folderFile(file("book/main")));
    }

    @Test
    void folderFileRefusesOtherFilesAndPathsLeavingTheFolder() {
        assertEquals(Optional.empty(), loader.folderFile(id("examplepack", "recipe/iron.json")));
        assertEquals(Optional.empty(), loader.folderFile(id("examplepack", "customquesting/quest/start/iron.txt")));
        assertEquals(
                Optional.empty(), loader.folderFile(id("examplepack", "customquesting/quest/../../../../evil.json")));
        assertEquals(Optional.empty(), loader.folderFile(id("..", "customquesting/quest/evil.json")));
        assertEquals(Optional.empty(), loader.folderFile(id("examplepack", "customquesting/quest/start/con.json")));
    }

    @Test
    void canonicalLaysOutAFileThatDecodes() {
        assertEquals(
                Either.left("{\n  \"format\": 1,\n  \"title\": \"Chapter\"\n}\n"),
                loader.canonical(file("chapter/start"), "{\"title\":\"Chapter\",\"format\":1}", NO_LOOKUP));
        assertEquals(
                Either.left("{\n  \"title\": \"Iron\"\n}\n"),
                loader.canonical(file("quest/start/iron"), "{ \"title\" : \"Iron\" }", NO_LOOKUP));
    }

    @Test
    void canonicalGivesTheDecodeErrorOfAFileThatDoesNot() {
        assertEquals(
                Optional.of(DecodeError.Reason.MISSING_FIELD),
                loader.canonical(file("quest/start/iron"), "{}", NO_LOOKUP)
                        .right()
                        .map(DecodeError::reason));
        assertEquals(
                Optional.of(DecodeError.Reason.INVALID_VALUE),
                loader.canonical(file("book/main"), "not json", NO_LOOKUP)
                        .right()
                        .map(DecodeError::reason));
    }

    @Test
    void canonicalDecodesAQuestWithItsBooksExperimentalFlag() throws IOException {
        write(folder, "examplepack/customquesting/book/main.json", "{\"format\":1,\"experimental\":true}");
        write(folder, "examplepack/customquesting/chapter/start.json", CHAPTER);
        String quest = "{\"title\":\"New\",\"tasks\":[{\"id\":\"a\",\"type\":\"customquesting:experimental\"}]}";
        assertEquals(
                Optional.of(DecodeError.Reason.EXPERIMENTAL_TYPE),
                loader.canonical(file("quest/start/new"), quest, NO_LOOKUP)
                        .right()
                        .map(DecodeError::reason));
        load(loader);
        assertEquals(
                Optional.empty(),
                loader.canonical(file("quest/start/new"), quest, NO_LOOKUP).right());
    }

    // Each event the loader logs while action runs, as its level and message, with any time in ms as ?.
    private static List<String> logs(Runnable action) {
        List<String> events = new ArrayList<>();
        Logger logger = (Logger) LogManager.getLogger(QuestLoader.class);
        Appender appender = new AbstractAppender("test", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                events.add(event.getLevel() + " "
                        + event.getMessage().getFormattedMessage().replaceAll(" in \\d+ ms", " in ? ms"));
            }
        };
        appender.start();
        logger.addAppender(appender);
        try {
            action.run();
        } finally {
            logger.removeAppender(appender);
        }
        return events;
    }

    private static List<String> warnings(List<String> logs) {
        return logs.stream().filter(line -> line.startsWith("WARN ")).toList();
    }

    private static List<String> infos(List<String> logs) {
        return logs.stream().filter(line -> line.startsWith("INFO ")).toList();
    }

    private void assertMatchesAFreshLoad() {
        Map<ResourceLocation, String> titles = titles();
        Map<ResourceLocation, DecodeError> errors = loader.errors();
        loader = newLoader();
        load(loader);
        assertEquals(titles, titles());
        assertEquals(errors, loader.errors());
    }

    private Map<ResourceLocation, String> titles() {
        QuestIndex index = loader.index();
        Map<ResourceLocation, String> titles = new HashMap<>();
        for (int quest = 0; quest < index.size(); quest++) {
            titles.put(index.id(quest), index.quest(quest).title().toComponent().getString());
        }
        return titles;
    }

    private Quest questAt(String path) {
        QuestIndex index = loader.index();
        return index.quest(index.indexOf(id("examplepack", path)));
    }

    private void load(QuestLoader questLoader) {
        try (CloseableResourceManager resources = resources()) {
            questLoader.apply(questLoader.prepare(resources, NO_REGISTRIES));
        }
    }

    private CloseableResourceManager resources() {
        return new MultiPackResourceManager(
                PackType.SERVER_DATA, List.of(pack("lower", lower), new FailingPack(folder), pack("higher", higher)));
    }

    private final class FailingPack extends PathPackResources {
        FailingPack(Path directory) {
            super(
                    new PackLocationInfo("folder", Component.literal("folder"), PackSource.DEFAULT, Optional.empty()),
                    directory);
        }

        @Override
        public @Nullable IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
            IoSupplier<InputStream> resource = super.getResource(type, id);
            return resource == null ? null : failing(resource);
        }

        @Override
        public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
            super.listResources(type, namespace, path, (id, resource) -> output.accept(id, failing(resource)));
        }

        private IoSupplier<InputStream> failing(IoSupplier<InputStream> resource) {
            return switch (failure) {
                case NONE -> resource;
                case OPEN ->
                    () -> {
                        throw new IOException("locked");
                    };
                case READ ->
                    () -> new InputStream() {
                        @Override
                        public int read() throws IOException {
                            throw new IOException("locked");
                        }

                        @Override
                        public int read(byte[] buffer, int offset, int length) throws IOException {
                            throw new IOException("locked");
                        }
                    };
            };
        }
    }

    private static PathPackResources pack(String id, Path directory) {
        return new PathPackResources(
                new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, Optional.empty()), directory);
    }

    private static Path write(Path pack, String path, String content) throws IOException {
        Path file = pack.resolve("data").resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        return file;
    }

    // Moves the modification time forward, so the change shows even on file systems with coarse timestamps.
    private static void modify(Path file, String content) throws IOException {
        FileTime before = Files.getLastModifiedTime(file);
        Files.writeString(file, content);
        Files.setLastModifiedTime(file, FileTime.fromMillis(before.toMillis() + 10_000));
    }

    private static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    private static ResourceLocation file(String path) {
        return ResourceLocation.fromNamespaceAndPath("examplepack", "customquesting/" + path + ".json");
    }
}
