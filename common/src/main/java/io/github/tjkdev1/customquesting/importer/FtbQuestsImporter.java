package io.github.tjkdev1.customquesting.importer;

import com.mojang.serialization.Codec;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.CanonicalWriter;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Dependencies;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestText;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.quest.Visibility;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.FileUtil;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// Converts the chapters and quests of an FTB Quests book to our files, and lists everything it couldn't convert
// exactly. Field meanings follow dev.ftb.mods.ftbquests.quest.BaseQuestFile, Chapter and Quest. See
// docs/COMPAT.md#importers.
final class FtbQuestsImporter {
    static final String NAMESPACE = "ftbquests";

    private static final String DEFAULT_LOCALE = "en_us";
    private static final Map<String, String> SHAPES = Map.of(
            "circle", "circle",
            "square", "square",
            "rsquare", "rounded_square",
            "diamond", "diamond",
            "hexagon", "hexagon");
    private static final Set<String> BOOK_FIELDS = Set.of("version", "fallback_locale", "default_quest_shape");
    // BaseQuestFile's defaults that aren't zero or empty.
    private static final CompoundTag BOOK_DEFAULTS = SnbtReader.read("""
            {
                default_autoclaim_rewards: "disabled"
                emergency_items_cooldown: 300
                loot_crate_no_drop: { passive: 4000, monster: 600, boss: 0 }
                grid_scale: 0.5d
                progression_mode: "linear"
                detection_delay: 20
                show_lock_icons: true
            }""");
    private static final Set<String> GROUP_FIELDS = Set.of("id", "title", "icon");
    private static final Set<String> CHAPTER_FIELDS = Set.of(
            "id",
            "group",
            "order_index",
            "filename",
            "title",
            "subtitle",
            "icon",
            "quests",
            "quest_links",
            "images",
            "default_quest_shape",
            "default_quest_size",
            "hide_quest_until_deps_visible",
            "hide_quest_until_deps_complete");
    private static final Set<String> QUEST_FIELDS = Set.of(
            "id",
            "title",
            "subtitle",
            "description",
            "icon",
            "x",
            "y",
            "shape",
            "size",
            "dependencies",
            "dependency_requirement",
            "min_required_dependencies",
            "invisible",
            "invisible_until_tasks",
            "hide",
            "hide_until_deps_visible",
            "hide_until_deps_complete",
            "optional",
            "tasks",
            "rewards");
    private static final Codec<Quest> QUEST_CODEC = Quest.codec(new TypeRegistry<>(), new TypeRegistry<>(), false);

    private final Path source;
    private final HolderLookup.Provider registries;
    private final List<String> report = new ArrayList<>();
    private CompoundTag lang = new CompoundTag();
    private String defaultShape = "";

    private FtbQuestsImporter(Path source, HolderLookup.Provider registries) {
        this.source = source;
        this.registries = registries;
    }

    record Result(int chapters, int quests, List<String> report) {}

    private record FtbChapter(String file, CompoundTag nbt, int group) {}

    static Path target(Path pack) {
        return pack.resolve("data").resolve(NAMESPACE).resolve(CustomQuesting.MOD_ID);
    }

    // source is FTB Quests' folder, config/ftbquests/quests, and has a chapters folder. Writes into target(pack), which
    // must not exist yet, so an import never overwrites files.
    static Result run(Path source, Path pack, HolderLookup.Provider registries) {
        return new FtbQuestsImporter(source, registries).convert(target(pack), hasBook(pack));
    }

    // A pack has one book, so the import writes one only into a pack without.
    private static boolean hasBook(Path pack) {
        Path data = pack.resolve("data");
        if (!Files.isDirectory(data)) {
            return false;
        }
        try (Stream<Path> namespaces = Files.list(data)) {
            return namespaces.anyMatch(namespace ->
                    Files.isDirectory(namespace.resolve(CustomQuesting.MOD_ID).resolve("book")));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Result convert(Path target, boolean packHasBook) {
        CompoundTag settings = Files.exists(source.resolve("data.snbt")) ? read("data.snbt") : new CompoundTag();
        String locale = settings.getString("fallback_locale").isEmpty()
                ? DEFAULT_LOCALE
                : settings.getString("fallback_locale");
        defaultShape = settings.getString("default_quest_shape");
        Set<String> settingProblems = new LinkedHashSet<>();
        reportUnknownFields(settings, BOOK_FIELDS, BOOK_DEFAULTS, settingProblems);
        report("data.snbt", settingProblems);
        readLang(locale);

        List<Book.ChapterGroup> groups = new ArrayList<>();
        Map<Long, Integer> groupIndexes = new HashMap<>();
        if (Files.exists(source.resolve("chapter_groups.snbt"))) {
            Set<String> keys = new HashSet<>();
            ListTag list = read("chapter_groups.snbt").getList("chapter_groups", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag group = list.getCompound(i);
                long id = id(group.get("id"), "chapter_groups.snbt");
                String where = "chapter_groups.snbt, group " + code(id);
                Set<String> problems = new LinkedHashSet<>();
                String title = plain(text(group, "title", "chapter_group", id, "title"), problems, "title");
                reportUnknownFields(group, GROUP_FIELDS, new CompoundTag(), problems);
                if (id != 0) {
                    groupIndexes.put(id, groups.size());
                }
                groups.add(new Book.ChapterGroup(
                        unique(slug(title, id), keys), title(title, code(id)), icon(group, problems)));
                report(where, problems);
            }
        }

        if (packHasBook && !groups.isEmpty()) {
            report.add("chapter_groups.snbt: " + groups.size()
                    + " chapter groups not converted: the pack already has a book, and a pack has only one");
            groups.clear();
        }
        ResourceLocation book = groups.isEmpty() ? null : ResourceLocation.fromNamespaceAndPath(NAMESPACE, "quests");

        List<FtbChapter> chapters = new ArrayList<>();
        try (Stream<Path> files = Files.list(source.resolve("chapters"))) {
            for (Path path : files.filter(path -> path.toString().endsWith(".snbt"))
                    .sorted()
                    .toList()) {
                String name = "chapters/" + path.getFileName();
                CompoundTag nbt = read(name);
                Tag group = nbt.get("group");
                long groupId = group == null || group.getAsString().isEmpty() ? 0 : id(group, name);
                chapters.add(new FtbChapter(name, nbt, groupIndexes.getOrDefault(groupId, -1)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        // FTB Quests lists the chapters of the default group first, then each group's, each by order_index.
        chapters.sort(Comparator.comparingInt(FtbChapter::group)
                .thenComparingInt(chapter -> chapter.nbt().getInt("order_index")));

        Map<Long, ResourceLocation> questIds = new HashMap<>();
        Set<Long> chapterIds = new HashSet<>();
        List<String> chapterPaths = new ArrayList<>();
        List<List<ResourceLocation>> chapterQuests = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        for (FtbChapter chapter : chapters) {
            String file = chapter.file();
            String name = file.substring("chapters/".length(), file.length() - ".snbt".length());
            String path = unique(slug(name, id(chapter.nbt().get("id"), file)), paths);
            chapterPaths.add(path);
            chapterIds.add(id(chapter.nbt().get("id"), file));
            Set<String> questPaths = new HashSet<>();
            List<ResourceLocation> ids = new ArrayList<>();
            ListTag quests = chapter.nbt().getList("quests", Tag.TAG_COMPOUND);
            for (int i = 0; i < quests.size(); i++) {
                CompoundTag quest = quests.getCompound(i);
                long id = id(quest.get("id"), file);
                String title = FtbText.plain(text(quest, "title", "quest", id, "title"), registries, problem -> {});
                ResourceLocation questId = ResourceLocation.fromNamespaceAndPath(
                        NAMESPACE, path + "/" + unique(slug(title, id), questPaths));
                if (questIds.put(id, questId) != null) {
                    throw new IllegalArgumentException(file + ": quest id " + code(id) + " is used twice");
                }
                ids.add(questId);
            }
            chapterQuests.add(ids);
        }

        if (book != null) {
            write(
                    target.resolve("book").resolve(book.getPath() + ".json"),
                    "book.json",
                    Book.CODEC,
                    new Book(
                            Book.DEFAULT.format(),
                            Book.DEFAULT.experimental(),
                            Book.DEFAULT.theme(),
                            Book.DEFAULT.claim(),
                            groups,
                            Book.DEFAULT.keybind(),
                            Book.DEFAULT.inventoryButton(),
                            Book.DEFAULT.bookItem()));
        }
        int questCount = 0;
        for (int order = 0; order < chapters.size(); order++) {
            FtbChapter chapter = chapters.get(order);
            String path = chapterPaths.get(order);
            writeChapter(target.resolve("chapter").resolve(path + ".json"), path, chapter, order, book, groups);
            ListTag quests = chapter.nbt().getList("quests", Tag.TAG_COMPOUND);
            for (int i = 0; i < quests.size(); i++) {
                CompoundTag quest = quests.getCompound(i);
                ResourceLocation id = chapterQuests.get(order).get(i);
                Path file = target.resolve("quest").resolve(id.getPath() + ".json");
                writeQuest(file, chapter, quest, id, questIds, chapterIds);
                questCount++;
            }
        }
        return new Result(chapters.size(), questCount, List.copyOf(report));
    }

    private void writeChapter(
            Path file,
            String path,
            FtbChapter chapter,
            int order,
            @Nullable ResourceLocation book,
            List<Book.ChapterGroup> groups) {
        CompoundTag nbt = chapter.nbt();
        long id = id(nbt.get("id"), chapter.file());
        Set<String> problems = new LinkedHashSet<>();
        String title = plain(text(nbt, "title", "chapter", id, "title"), problems, "title");
        List<String> subtitle = lines(nbt, "subtitle", "chapter", id, "chapter_subtitle");
        String description = String.join(
                "\n",
                subtitle.stream().map(line -> plain(line, problems, "subtitle")).toList());
        reportUnknownFields(nbt, CHAPTER_FIELDS, new CompoundTag(), problems);
        int links = nbt.getList("quest_links", Tag.TAG_COMPOUND).size();
        if (links > 0) {
            problems.add(links + " quest links not converted");
        }
        int images = nbt.getList("images", Tag.TAG_COMPOUND).size();
        if (images > 0) {
            problems.add(images + " images not converted");
        }
        write(
                file,
                "chapter.json",
                Chapter.CODEC,
                new Chapter(
                        Book.DEFAULT.format(),
                        book,
                        order,
                        title(title, path),
                        icon(nbt, problems),
                        description.isEmpty() ? null : new QuestText.Literal(description),
                        book == null || chapter.group() < 0
                                ? null
                                : groups.get(chapter.group()).id(),
                        List.of()));
        report(chapter.file(), problems);
    }

    private void writeQuest(
            Path file,
            FtbChapter chapter,
            CompoundTag nbt,
            ResourceLocation questId,
            Map<Long, ResourceLocation> questIds,
            Set<Long> chapterIds) {
        long id = id(nbt.get("id"), chapter.file());
        CompoundTag chapterNbt = chapter.nbt();
        Set<String> problems = new LinkedHashSet<>();
        String title = plain(text(nbt, "title", "quest", id, "title"), problems, "title");
        if (title.isEmpty()) {
            problems.add("no title, so it's titled with its FTB Quests id");
        }
        String subtitle = plain(text(nbt, "subtitle", "quest", id, "quest_subtitle"), problems, "subtitle");
        Dependencies dependencies = dependencies(nbt, chapter.file(), questIds, chapterIds, problems);
        boolean hasDependencies = !dependencies.equals(new Dependencies.All(List.of()));
        reportUnknownFields(nbt, QUEST_FIELDS, new CompoundTag(), problems);
        // TODO(#231): convert tasks and rewards.
        int tasks = nbt.getList("tasks", Tag.TAG_COMPOUND).size();
        if (tasks > 0) {
            problems.add(tasks + " tasks not converted");
        }
        int rewards = nbt.getList("rewards", Tag.TAG_COMPOUND).size();
        if (rewards > 0) {
            problems.add(rewards + " rewards not converted");
        }
        String description = FtbText.markup(
                lines(nbt, "description", "quest", id, "quest_desc"),
                registries,
                problem -> problems.add("description: " + problem));
        double size = nbt.getDouble("size") > 0
                ? nbt.getDouble("size")
                : chapterNbt.contains("default_quest_size", Tag.TAG_DOUBLE)
                        ? chapterNbt.getDouble("default_quest_size")
                        : 1;
        write(
                file,
                "quest.json",
                QUEST_CODEC,
                new Quest(
                        title(title, code(id)),
                        subtitle.isEmpty() ? null : new QuestText.Literal(subtitle),
                        icon(nbt, problems),
                        new Quest.Position(nbt.getDouble("x"), nbt.getDouble("y")),
                        shape(nbt, chapterNbt, problems),
                        size > 0 ? size : 1,
                        dependencies,
                        visibility(nbt, chapterNbt, hasDependencies, problems),
                        description.isEmpty() ? null : new QuestText.Literal(description),
                        Quest.TasksRequired.ALL,
                        List.of(),
                        List.of(),
                        nbt.getBoolean("optional"),
                        null,
                        List.of(),
                        null));
        report(chapter.file() + ", quest " + code(id) + " (" + questId + ")", problems);
    }

    private Dependencies dependencies(
            CompoundTag nbt,
            String file,
            Map<Long, ResourceLocation> questIds,
            Set<Long> chapterIds,
            Set<String> problems) {
        List<Long> ids = new ArrayList<>();
        if (nbt.contains("dependencies", Tag.TAG_INT_ARRAY)) {
            for (int id : nbt.getIntArray("dependencies")) {
                ids.add((long) id);
            }
        } else {
            ListTag list = nbt.getList("dependencies", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                ids.add(id(list.get(i), file));
            }
        }
        Set<ResourceLocation> quests = new LinkedHashSet<>();
        // FTB Quests drops a dependency that names nothing, but keeps one on a chapter.
        int ftbDependencies = 0;
        for (long id : ids) {
            ResourceLocation quest = questIds.get(id);
            if (quest != null) {
                quests.add(quest);
                ftbDependencies++;
            } else if (chapterIds.contains(id)) {
                ftbDependencies++;
                problems.add("dependency on chapter " + code(id) + " not converted");
            } else {
                problems.add("dependency " + code(id) + " names no quest and was dropped");
            }
        }
        List<ResourceLocation> list = List.copyOf(quests);
        String requirement = nbt.getString("dependency_requirement");
        if (requirement.endsWith("_started")) {
            problems.add("dependency_requirement " + requirement + " became completed");
        }
        int min = nbt.getInt("min_required_dependencies");
        if (min > ftbDependencies) {
            problems.add("min_required_dependencies " + min + " is more than the " + ftbDependencies
                    + " dependencies, so FTB Quests never unlocks it; it now needs all of them");
        } else if (min > list.size()) {
            problems.add("min_required_dependencies " + min + " counted dependencies that weren't converted;"
                    + " it now needs all of them");
        }
        if (min > 0 && min < list.size()) {
            return new Dependencies.CountOf(min, list);
        }
        if (min <= 0 && requirement.startsWith("one_") && list.size() > 1) {
            return new Dependencies.Any(list);
        }
        return new Dependencies.All(list);
    }

    // FTB Quests shows a quest once any dependency is visible, or as its flags say. The chapter's flags apply when the
    // quest doesn't set its own.
    private static Visibility visibility(
            CompoundTag nbt, CompoundTag chapter, boolean hasDependencies, Set<String> problems) {
        if (nbt.getBoolean("invisible")) {
            if (nbt.getInt("invisible_until_tasks") > 0) {
                problems.add("invisible_until_tasks not converted: it stays secret until completed");
            }
            return Visibility.SECRET;
        }
        if (hasDependencies && flag(nbt, "hide_until_deps_complete", chapter, "hide_quest_until_deps_complete")) {
            return Visibility.HIDDEN;
        }
        String hideUntilVisible = nbt.contains("hide") ? "hide" : "hide_until_deps_visible";
        if (hasDependencies && flag(nbt, hideUntilVisible, chapter, "hide_quest_until_deps_visible")) {
            problems.add("hide_until_deps_visible not converted: it's always visible");
        }
        return Visibility.VISIBLE;
    }

    private static boolean flag(CompoundTag nbt, String key, CompoundTag chapter, String chapterKey) {
        return nbt.contains(key) ? nbt.getBoolean(key) : chapter.getBoolean(chapterKey);
    }

    private @Nullable String shape(CompoundTag nbt, CompoundTag chapter, Set<String> problems) {
        String shape = nbt.getString("shape");
        for (String fallback : List.of(chapter.getString("default_quest_shape"), defaultShape)) {
            if (shape.isEmpty() || shape.equals("default")) {
                shape = fallback;
            }
        }
        if (shape.isEmpty() || shape.equals("default")) {
            return null;
        }
        String converted = SHAPES.get(shape);
        if (converted == null) {
            problems.add("shape " + shape + " not converted");
        }
        return converted;
    }

    // The icon is an item stack. Only its item converts, and only if the game has it.
    private @Nullable ResourceLocation icon(CompoundTag nbt, Set<String> problems) {
        String item = switch (nbt.get("icon")) {
            case StringTag string -> string.getAsString();
            case CompoundTag stack -> {
                if (stack.contains("components") || stack.contains("tag")) {
                    problems.add("icon components not converted");
                }
                yield stack.getString("id");
            }
            case null, default -> "";
        };
        if (item.isEmpty()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(item);
        if (id == null
                || registries
                        .lookupOrThrow(Registries.ITEM)
                        .get(ResourceKey.create(Registries.ITEM, id))
                        .isEmpty()) {
            problems.add("icon " + item + " isn't an item in this game");
            return null;
        }
        return id;
    }

    private static void reportUnknownFields(
            CompoundTag nbt, Set<String> converted, CompoundTag defaults, Set<String> problems) {
        nbt.getAllKeys().stream()
                .filter(key -> !converted.contains(key)
                        && !isDefault(nbt.get(key))
                        && !Objects.equals(nbt.get(key), defaults.get(key)))
                .sorted()
                .forEach(key -> problems.add("field " + key + " not converted"));
    }

    // FTB Quests writes some fields even when they hold their default, which needs no conversion.
    private static boolean isDefault(@Nullable Tag tag) {
        return switch (tag) {
            case NumericTag number -> number.getAsDouble() == 0;
            case StringTag string -> string.getAsString().isEmpty();
            case CollectionTag<?> collection -> collection.isEmpty();
            case CompoundTag compound -> compound.isEmpty();
            case null, default -> false;
        };
    }

    // A legacy file keeps the text in the object; a newer one keeps it in lang/<locale>.snbt under <kind>.<id>.<key>.
    private String text(CompoundTag nbt, String legacyKey, String kind, long id, String key) {
        if (nbt.contains(legacyKey, Tag.TAG_STRING)) {
            return nbt.getString(legacyKey);
        }
        return lang.getString(kind + "." + code(id) + "." + key);
    }

    private List<String> lines(CompoundTag nbt, String legacyKey, String kind, long id, String key) {
        String langKey = kind + "." + code(id) + "." + key;
        Tag tag = nbt.contains(legacyKey, Tag.TAG_LIST) ? nbt.get(legacyKey) : lang.get(langKey);
        return switch (tag) {
            case ListTag list -> list.stream().map(Tag::getAsString).toList();
            case StringTag string -> List.of(string.getAsString());
            case null, default -> List.of();
        };
    }

    private String plain(String text, Set<String> problems, String field) {
        return FtbText.plain(text, registries, problem -> problems.add(field + ": " + problem));
    }

    private void readLang(String locale) {
        Path folder = source.resolve("lang");
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (Stream<Path> files = Files.list(folder)) {
            for (Path path : files.sorted().toList()) {
                String name = path.getFileName().toString();
                if (name.equals(locale + ".snbt")) {
                    lang = read("lang/" + name);
                } else {
                    report.add("lang/" + name + ": not converted; only " + locale + " was");
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private CompoundTag read(String file) {
        try {
            return SnbtReader.read(Files.readString(source.resolve(file), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(file + ": " + e.getMessage(), e);
        }
    }

    private void report(String where, Set<String> problems) {
        problems.forEach(problem -> report.add(where + ": " + problem));
    }

    private static <A> void write(Path file, String schema, Codec<A> codec, A value) {
        try {
            Files.createDirectories(file.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        CanonicalWriter.write(file, schema, codec, value);
    }

    private static QuestText title(String text, String fallback) {
        return new QuestText.Literal(text.isEmpty() ? fallback : text);
    }

    // Ids are paths, so a title becomes lowercase words joined by _. A title without letters or digits uses the id, and
    // a name Windows reserves, which QuestLoader won't load, gets a trailing _.
    private static String slug(String text, long id) {
        String slug =
                text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) {
            return code(id).toLowerCase(Locale.ROOT);
        }
        return FileUtil.isPathPortable(Path.of(slug)) ? slug : slug + "_";
    }

    private static String unique(String slug, Set<String> taken) {
        String candidate = slug;
        for (int n = 2; !taken.add(candidate); n++) {
            candidate = slug + "_" + n;
        }
        return candidate;
    }

    // FTB Quests writes ids as 16 hex digits, sometimes after #, and older files as numbers.
    private static long id(@Nullable Tag tag, String file) {
        if (tag instanceof NumericTag number) {
            return number.getAsLong();
        }
        if (tag instanceof StringTag string) {
            String text = string.getAsString();
            try {
                return Long.parseUnsignedLong(text.startsWith("#") ? text.substring(1) : text, 16);
            } catch (NumberFormatException notHex) {
                throw new IllegalArgumentException(file + ": id " + text + " isn't hex", notHex);
            }
        }
        throw new IllegalArgumentException(file + ": an id is missing");
    }

    private static String code(long id) {
        return String.format(Locale.ROOT, "%016X", id);
    }
}
