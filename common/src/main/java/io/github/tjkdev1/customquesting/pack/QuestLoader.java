package io.github.tjkdev1.customquesting.pack;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JavaOps;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.network.BookSync;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.CanonicalWriter;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.FileUtil;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.Registry;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceFilterSection;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Decodes the book, chapter and quest files under data/<namespace>/customquesting/ and links them into a QuestIndex.
// A data pack load decodes every file; reloadChanged decodes the changed files in the pack folder over the last load.
// Files decode with the registries of the data pack load, so Mojang codecs in them can name enchantments and other
// data pack registry entries. See docs/DESIGN.md#reloading and docs/FORMAT.md#bad-data.
public final class QuestLoader {
    private static final Logger LOGGER = LoggerFactory.getLogger(QuestLoader.class);
    // A missing position is the quest's default; a broken one leaves the error node without a position.
    private static final Codec<Quest.Position> POSITION = Quest.Position.CODEC
            .optionalFieldOf("position", Quest.Position.ORIGIN)
            .codec();
    private static final String DIRECTORY = CustomQuesting.MOD_ID;
    private static final String EXTENSION = ".json";
    // Some file systems store modification times in whole seconds, FAT in steps of 2 s.
    private static final Duration TIME_STEP = Duration.ofSeconds(2);
    private static final ResourceLocation DEFAULT_BOOK =
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "default");

    private final Path folder;
    private final Path data;
    private final Codec<Quest> stableQuest;
    private final Codec<Quest> experimentalQuest;
    private Decoded decoded = Decoded.EMPTY;
    private QuestIndex index = link(Decoded.EMPTY);
    private BookSync sync = BookSync.EMPTY;
    private Map<Path, Stamp> modified = Map.of();
    private List<Layer> layers = List.of();
    // Before the first data pack load, a file that names a registry entry fails to decode.
    private RegistryOps<?> ops =
            HolderLookup.Provider.create(Stream.empty()).createSerializationContext(JsonOps.INSTANCE);

    public QuestLoader(
            Path configDirectory, TypeRegistry<TaskType<?>> taskTypes, TypeRegistry<RewardType<?>> rewardTypes) {
        this.folder = QuestPackSource.folder(configDirectory);
        this.data = folder.resolve(PackType.SERVER_DATA.getDirectory());
        this.stableQuest = Quest.codec(taskTypes, rewardTypes, false);
        this.experimentalQuest = Quest.codec(taskTypes, rewardTypes, true);
    }

    public Path folder() {
        return folder;
    }

    public QuestIndex index() {
        return index;
    }

    public BookSync sync() {
        return sync;
    }

    // Every file that failed to decode, by file id, such as examplepack:customquesting/book/main.json. The quest files
    // among them are skipped in index() too.
    public Map<ResourceLocation, DecodeError> errors() {
        return decoded.errors();
    }

    // The listener for one data pack load, given the registry lookup vanilla gives RecipeManager for that load. While
    // the load runs, the lookup creates the tags the files name; they're bound once the load is done.
    public PreparableReloadListener listener(HolderLookup.Provider registries) {
        RegistryOps<?> loadOps = RegistryOps.create(JsonOps.INSTANCE, new RegistryOps.RegistryInfoLookup() {
            @Override
            public <T> Optional<RegistryOps.RegistryInfo<T>> lookup(ResourceKey<? extends Registry<? extends T>> key) {
                return registries
                        .lookup(key)
                        .map(lookup ->
                                new RegistryOps.RegistryInfo<>(owner(lookup), lookup, lookup.registryLifecycle()));
            }
        });
        return new SimplePreparableReloadListener<Prepared>() {
            @Override
            protected Prepared prepare(ResourceManager resources, ProfilerFiller profiler) {
                return QuestLoader.this.prepare(resources, loadOps);
            }

            @Override
            protected void apply(Prepared prepared, ResourceManager resources, ProfilerFiller profiler) {
                QuestLoader.this.apply(prepared);
            }
        };
    }

    // Vanilla wraps each registry's lookup in delegates for the load, but only the registry's own lookup owns its
    // holders, and BookSync can encode a holder only against its owner.
    static <T> HolderOwner<T> owner(HolderLookup.RegistryLookup<T> lookup) {
        HolderLookup.RegistryLookup<T> owner = lookup;
        while (owner instanceof HolderLookup.RegistryLookup.Delegate<T> delegate) {
            owner = delegate.parent();
        }
        return owner;
    }

    Prepared prepare(ResourceManager resources, RegistryOps<?> loadOps) {
        long start = System.nanoTime();
        // Listed before the files are read, so a file written during the load counts as changed at the next
        // quest-only reload instead of being missed.
        Map<Path, Stamp> listed = listFolder();
        Map<ResourceLocation, Resource> found = resources.listResources(DIRECTORY, file -> Kind.of(file) != null);
        Update update = update(
                Decoded.EMPTY,
                found.keySet(),
                file -> Optional.ofNullable(found.get(file)).map(resource -> resource::open),
                loadOps);
        // Top first. Each pack's filter is read here once, not at every quest-only reload.
        List<Layer> layers = resources
                .listPacks()
                .map(pack -> new Layer(pack, filter(pack)))
                .toList()
                .reversed();
        return new Prepared(update, markUnread(listed, update), layers, loadOps, System.nanoTime() - start);
    }

    void apply(Prepared prepared) {
        long start = System.nanoTime();
        int errors = swap(prepared.update(), BookSync.EMPTY, prepared.ops());
        modified = prepared.modified();
        layers = prepared.layers();
        ops = prepared.ops();
        logSummary(prepared.nanos() + System.nanoTime() - start, errors);
    }

    // Each changed file is looked up in the packs of the last data pack load, top first, as /reload would: a higher
    // pack still overrides the folder, a deleted file falls back to a lower pack, and a higher pack's filter hides
    // the copies below it. Files decode with the registries of that load. Returns the chapters whose files changed.
    public Set<ResourceLocation> reloadChanged() {
        long start = System.nanoTime();
        Map<Path, Stamp> listed = listFolder();
        Set<Path> changed = new HashSet<>(modified.keySet());
        changed.removeAll(listed.keySet());
        listed.forEach((path, stamp) -> {
            if (!unchanged(path, modified.get(path), stamp)) {
                changed.add(path);
            }
        });
        Set<ResourceLocation> files = new HashSet<>();
        for (Path path : changed) {
            ResourceLocation id = fileId(path);
            if (id == null) {
                LOGGER.warn("Skipped {}: its path isn't a valid resource location", path);
            } else {
                files.add(id);
            }
        }
        List<Layer> current = layers;
        Update update = update(decoded, files, file -> findTopmost(current, file), ops);
        int errors = swap(update, sync, ops);
        modified = markUnread(listed, update);
        logSummary(System.nanoTime() - start, errors);
        return update.chapters();
    }

    // The pack folder's copy of a book, chapter or quest file, by file id. Empty for any other file, and for a path
    // with
    // a segment such as .. or a name Windows reserves.
    public Optional<Path> folderFile(ResourceLocation file) {
        if (Kind.of(file) == null) {
            return Optional.empty();
        }
        return FileUtil.decomposePath(file.getNamespace() + "/" + file.getPath())
                .result()
                .map(segments -> FileUtil.resolvePath(data, segments))
                .filter(path -> FileUtil.isPathPortable(data.relativize(path)));
    }

    // content decoded as the file folderFile accepted and laid out in canonical form, or the first decode error. A
    // quest decodes with its book's experimental flag as last loaded. registries are the running server's: the lookup
    // a data pack load decodes with can't encode, because its registries aren't the owners of the entries it gives.
    public Either<String, DecodeError> canonical(
            ResourceLocation file, String content, HolderLookup.Provider registries) {
        RegistryOps<?> editOps = registries.createSerializationContext(JsonOps.INSTANCE);
        Kind kind = Kind.of(file);
        if (kind == null) {
            throw new IllegalArgumentException(file + " isn't a book, chapter or quest file");
        }
        return switch (kind) {
            case BOOK -> canonical(content, kind, Book.CODEC, editOps);
            case CHAPTER -> canonical(content, kind, Chapter.CODEC, editOps);
            case QUEST ->
                canonical(
                        content,
                        kind,
                        isExperimental(kind.id(file), withDefault(decoded.books()), decoded.chapters())
                                ? experimentalQuest
                                : stableQuest,
                        editOps);
        };
    }

    private static <T> Either<String, DecodeError> canonical(
            String content, Kind kind, Codec<T> codec, RegistryOps<?> editOps) {
        return parse(content, codec, editOps)
                .mapLeft(value ->
                        CanonicalWriter.format(kind.schema(), codec, value, editOps.withParent(JavaOps.INSTANCE)));
    }

    // The quest-only reload on a running server. It migrates progress to the new book before anything writes to it
    // and restarts the online players' tasks from it, then sends every player a manifest, because the new BookSync
    // answers only players it sent one.
    public Set<ResourceLocation> reloadChanged(MinecraftServer server) {
        Set<ResourceLocation> chapters = reloadChanged();
        QuestStates.of(server, index);
        sync.sendManifests(server);
        return chapters;
    }

    // Decodes files over previous; a file the lookup can't find is removed. Books and chapters decode first, because a
    // quest's codec depends on its book's experimental flag. That flag can change without the quest file changing,
    // so the quests whose flag changed decode again too.
    private Update update(
            Decoded previous,
            Set<ResourceLocation> files,
            Function<ResourceLocation, Optional<IoSupplier<InputStream>>> lookup,
            RegistryOps<?> ops) {
        Map<ResourceLocation, Book> books = new HashMap<>(previous.books());
        Map<ResourceLocation, Chapter> chapters = new HashMap<>(previous.chapters());
        Map<ResourceLocation, Quest> quests = new HashMap<>(previous.quests());
        Map<ResourceLocation, DecodeError> errors = new HashMap<>(previous.errors());
        Map<ResourceLocation, Quest.Position> positions = new HashMap<>(previous.positions());
        Set<ResourceLocation> decodedFiles = new HashSet<>();
        Set<ResourceLocation> changedChapters = new HashSet<>();
        Set<ResourceLocation> questFiles = new HashSet<>();
        Set<ResourceLocation> unread = ConcurrentHashMap.newKeySet();
        boolean booksChanged = false;
        for (ResourceLocation file : files) {
            Kind kind = Kind.of(file);
            if (kind == null) {
                continue;
            }
            ResourceLocation id = kind.id(file);
            switch (kind) {
                case BOOK -> {
                    books.remove(id);
                    errors.remove(file);
                    read(file, Book.CODEC, lookup, ops, unread)
                            .ifPresent(result -> result.ifLeft(book -> books.put(id, book))
                                    .ifRight(error -> errors.put(file, error)));
                    decodedFiles.add(file);
                    booksChanged = true;
                }
                case CHAPTER -> {
                    chapters.remove(id);
                    errors.remove(file);
                    read(file, Chapter.CODEC, lookup, ops, unread)
                            .ifPresent(result -> result.ifLeft(chapter -> chapters.put(id, chapter))
                                    .ifRight(error -> errors.put(file, error)));
                    decodedFiles.add(file);
                    changedChapters.add(id);
                }
                case QUEST -> questFiles.add(file);
            }
        }
        if (booksChanged) {
            changedChapters.addAll(previous.chapters().keySet());
            changedChapters.addAll(chapters.keySet());
        }
        Map<ResourceLocation, Book> linkedBooks = withDefault(books);
        if (booksChanged || !changedChapters.isEmpty()) {
            Map<ResourceLocation, Book> previousBooks = withDefault(previous.books());
            for (ResourceLocation file : previousQuestFiles(previous)) {
                ResourceLocation id = Kind.QUEST.id(file);
                if (isExperimental(id, previousBooks, previous.chapters())
                        != isExperimental(id, linkedBooks, chapters)) {
                    questFiles.add(file);
                }
            }
        }
        for (ResourceLocation file : questFiles) {
            ResourceLocation id = Kind.QUEST.id(file);
            quests.remove(id);
            errors.remove(file);
            positions.remove(file);
            decodedFiles.add(file);
            changedChapters.add(QuestIndex.chapterOf(id));
        }
        // Each file's codec only reads the maps above, so the quests decode on parallel threads. Inside the reload's
        // ForkJoinPool, the parallel stream runs on that pool.
        List<Map.Entry<ResourceLocation, Either<Quest, DecodeError>>> results = questFiles.parallelStream()
                .flatMap(file -> {
                    Codec<Quest> codec = isExperimental(Kind.QUEST.id(file), linkedBooks, chapters)
                            ? experimentalQuest
                            : stableQuest;
                    return read(file, codec, lookup, ops, unread).map(result -> Map.entry(file, result)).stream();
                })
                .toList();
        for (Map.Entry<ResourceLocation, Either<Quest, DecodeError>> result : results) {
            ResourceLocation file = result.getKey();
            result.getValue()
                    .ifLeft(quest -> quests.put(Kind.QUEST.id(file), quest))
                    .ifRight(error -> {
                        errors.put(file, error);
                        read(file, POSITION, lookup, ops, unread)
                                .flatMap(position -> position.left())
                                .ifPresent(position -> positions.put(file, position));
                    });
        }
        return new Update(
                new Decoded(
                        Map.copyOf(books),
                        Map.copyOf(chapters),
                        Map.copyOf(quests),
                        Map.copyOf(errors),
                        Map.copyOf(positions)),
                decodedFiles,
                Set.copyOf(changedChapters),
                Set.copyOf(unread));
    }

    // A folder file that couldn't be read gets a stamp no listing matches, so the next quest-only reload reads it
    // again, or removes it if it's gone.
    private Map<Path, Stamp> markUnread(Map<Path, Stamp> listed, Update update) {
        Map<Path, Stamp> stamps = new HashMap<>(listed);
        update.unread()
                .forEach(file -> stamps.computeIfPresent(
                        data.resolve(file.getNamespace()).resolve(file.getPath()), (path, stamp) -> Stamp.UNREAD));
        return stamps;
    }

    private static List<ResourceLocation> previousQuestFiles(Decoded previous) {
        List<ResourceLocation> files = new ArrayList<>(previous.quests().size());
        previous.quests().keySet().forEach(id -> files.add(Kind.QUEST.file(id)));
        previous.errors().keySet().stream()
                .filter(file -> Kind.of(file) == Kind.QUEST)
                .forEach(files::add);
        return files;
    }

    // A quest in a chapter without a file gets skipped when linking, so its flag doesn't matter.
    private static boolean isExperimental(
            ResourceLocation quest, Map<ResourceLocation, Book> books, Map<ResourceLocation, Chapter> chapters) {
        Chapter chapter = chapters.get(QuestIndex.chapterOf(quest));
        if (chapter == null) {
            return false;
        }
        Book book = books.get(QuestIndex.bookOf(chapter, books));
        return book != null && book.experimental();
    }

    private static Map<ResourceLocation, Book> withDefault(Map<ResourceLocation, Book> books) {
        return books.isEmpty() ? Map.of(DEFAULT_BOOK, Book.DEFAULT) : books;
    }

    private static QuestIndex link(Decoded decoded) {
        List<QuestIndex.Skipped> skipped = new ArrayList<>();
        decoded.errors().forEach((file, error) -> {
            if (Kind.of(file) == Kind.QUEST) {
                skipped.add(new QuestIndex.Skipped(
                        Kind.QUEST.id(file), decoded.positions().get(file), error));
            }
        });
        return new QuestIndex(withDefault(decoded.books()), decoded.chapters(), decoded.quests(), skipped);
    }

    // Links the update and swaps it in, with the public parts of unchanged chapters taken from previous. Logs the files
    // it decoded that failed, the link problems in the chapters it changed, and the link problems elsewhere that the
    // previous index didn't have, and the same for book files and chapters outside the loaded book. Returns the number
    // of files with errors in the whole book.
    private int swap(Update update, BookSync previous, RegistryOps<?> ops) {
        Decoded next = update.decoded();
        QuestIndex linked = link(next);
        next.errors().forEach((file, error) -> {
            if (update.files().contains(file)) {
                LOGGER.warn("Skipped {}{}", file, describe(error));
            }
        });
        for (ResourceLocation chapter : update.chapters()) {
            for (QuestIndex.Skipped quest : linked.skipped(chapter)) {
                if (quest.error().reason() == DecodeError.Reason.UNKNOWN_CHAPTER) {
                    LOGGER.warn("Skipped {}{}", Kind.QUEST.file(quest.quest()), describe(quest.error()));
                }
            }
        }
        for (QuestIndex.BookProblem problem : linked.bookProblems()) {
            boolean extra = problem.error().reason() == DecodeError.Reason.EXTRA_BOOK;
            ResourceLocation file = extra ? Kind.BOOK.file(problem.id()) : Kind.CHAPTER.file(problem.id());
            if (update.files().contains(file) || !index.bookProblems().contains(problem)) {
                LOGGER.warn("{} {}{}", extra ? "Skipped" : "Moved", file, describe(problem.error()));
            }
        }
        int withProblems = linked.bookProblems().size();
        for (int quest = 0; quest < linked.size(); quest++) {
            List<DecodeError> problems = linked.problems(quest);
            if (problems.isEmpty()) {
                continue;
            }
            withProblems++;
            ResourceLocation id = linked.id(quest);
            int old = index.indexOf(id);
            if (!update.chapters().contains(QuestIndex.chapterOf(id)) && old >= 0) {
                List<DecodeError> known = index.problems(old);
                problems = problems.stream()
                        .filter(problem -> !known.contains(problem))
                        .toList();
            }
            if (!problems.isEmpty()) {
                StringJoiner described = new StringJoiner(", ");
                problems.forEach(problem -> described.add(describe(problem)));
                LOGGER.warn("Linked {} with problems: {}", Kind.QUEST.file(id), described);
            }
        }
        Map<ResourceLocation, Book> books = withDefault(next.books());
        ResourceLocation book = QuestIndex.defaultBook(books.keySet());
        sync = BookSync.build(
                Objects.requireNonNull(books.get(book)),
                linked.chaptersOf(book),
                next.chapters(),
                linked,
                stableQuest,
                ops,
                previous,
                update.chapters());
        decoded = next;
        index = linked;
        int unknownChapters = next.quests().size() - linked.size();
        return next.errors().size() + unknownChapters + withProblems;
    }

    private static String describe(DecodeError error) {
        return "#" + error.path() + " " + error.reason().name().toLowerCase(Locale.ROOT) + " " + error.value();
    }

    private void logSummary(long nanos, int errors) {
        long millis = TimeUnit.NANOSECONDS.toMillis(nanos);
        int chapters = decoded.chapters().size();
        if (errors == 0) {
            LOGGER.info("Loaded {} quests in {} chapters in {} ms", index.size(), chapters, millis);
        } else {
            LOGGER.info(
                    "Loaded {} quests in {} chapters in {} ms. Files with errors: {}",
                    index.size(),
                    chapters,
                    millis,
                    errors);
        }
    }

    // Empty if no pack has the file. A file that can't be read gets an error and joins unread.
    private static <T> Optional<Either<T, DecodeError>> read(
            ResourceLocation file,
            Codec<T> codec,
            Function<ResourceLocation, Optional<IoSupplier<InputStream>>> lookup,
            RegistryOps<?> ops,
            Set<ResourceLocation> unread) {
        Optional<IoSupplier<InputStream>> resource = lookup.apply(file);
        if (resource.isEmpty()) {
            return Optional.empty();
        }
        // Read before parsing, because Gson reports a syntax error as an IOException too.
        String text;
        try (InputStream stream = resource.get().get()) {
            text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            unread.add(file);
            return Optional.of(invalid(e));
        }
        return Optional.of(parse(text, codec, ops));
    }

    private static <T> Either<T, DecodeError> parse(String text, Codec<T> codec, RegistryOps<?> ops) {
        Dynamic<?> json;
        try {
            json = new Dynamic<>(ops.withParent(JsonOps.INSTANCE), GsonHelper.parse(text));
        } catch (RuntimeException e) {
            // Gson's JsonParseException, for a file that isn't a JSON object.
            return invalid(e);
        }
        return codec.parse(json).mapOrElse(Either::left, error -> Either.right(DecodeError.of(error)));
    }

    private static <T> Either<T, DecodeError> invalid(Exception e) {
        return Either.right(new DecodeError("", DecodeError.Reason.INVALID_VALUE, String.valueOf(e.getMessage())));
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

    private static Optional<IoSupplier<InputStream>> findTopmost(List<Layer> layers, ResourceLocation id) {
        for (Layer layer : layers) {
            IoSupplier<InputStream> resource = layer.pack().getResource(PackType.SERVER_DATA, id);
            if (resource != null) {
                return Optional.of(resource);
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

    // The folder under data/<namespace>/customquesting/ a file is in. A file's id is its path below that folder,
    // without the extension.
    private enum Kind {
        BOOK("book"),
        CHAPTER("chapter"),
        QUEST("quest");

        private final String prefix;
        private final String schema;

        Kind(String folder) {
            this.prefix = DIRECTORY + "/" + folder + "/";
            this.schema = folder + EXTENSION;
        }

        String schema() {
            return schema;
        }

        // Null for any other file under customquesting/.
        static @Nullable Kind of(ResourceLocation file) {
            String path = file.getPath();
            if (!path.endsWith(EXTENSION)) {
                return null;
            }
            for (Kind kind : values()) {
                if (path.startsWith(kind.prefix)) {
                    return kind;
                }
            }
            return null;
        }

        ResourceLocation id(ResourceLocation file) {
            return file.withPath(path -> path.substring(prefix.length(), path.length() - EXTENSION.length()));
        }

        ResourceLocation file(ResourceLocation id) {
            return id.withPath(path -> prefix + path + EXTENSION);
        }
    }

    // Every decoded file by id, and every file that failed to decode by file id. positions has the position of each
    // quest file that failed, if its position field decodes, so operators see its error node there.
    record Decoded(
            Map<ResourceLocation, Book> books,
            Map<ResourceLocation, Chapter> chapters,
            Map<ResourceLocation, Quest> quests,
            Map<ResourceLocation, DecodeError> errors,
            Map<ResourceLocation, Quest.Position> positions) {
        static final Decoded EMPTY = new Decoded(Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
    }

    // files are the file ids decoded or removed; chapters are those whose files changed, and every chapter if a book
    // file changed. unread are the files that couldn't be read.
    record Update(
            Decoded decoded,
            Set<ResourceLocation> files,
            Set<ResourceLocation> chapters,
            Set<ResourceLocation> unread) {}

    record Prepared(Update update, Map<Path, Stamp> modified, List<Layer> layers, RegistryOps<?> ops, long nanos) {}

    // content is set only for a file written within TIME_STEP before it was listed.
    record Stamp(FileTime time, long size, @Nullable ByteBuffer content) {
        static final Stamp UNREAD = new Stamp(FileTime.fromMillis(0), -1, null);
    }

    record Layer(PackResources pack, @Nullable ResourceFilterSection filter) {
        // The same test MultiPackResourceManager makes: any pattern matches the namespace and any pattern the path.
        boolean filters(ResourceLocation id) {
            return filter != null
                    && filter.isNamespaceFiltered(id.getNamespace())
                    && filter.isPathFiltered(id.getPath());
        }
    }
}
