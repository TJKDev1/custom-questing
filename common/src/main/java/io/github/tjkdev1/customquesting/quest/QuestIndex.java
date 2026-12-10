package io.github.tjkdev1.customquesting.quest;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.ints.IntLists;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// The loaded book, linked once per load. Each linked quest has a dense index for fastutil collections. See
// docs/DESIGN.md#scale and docs/FORMAT.md#bad-data.
public final class QuestIndex {
    private final Object2IntOpenHashMap<ResourceLocation> indexes = new Object2IntOpenHashMap<>();
    private final ResourceLocation[] ids;
    private final Quest[] quests;
    private final IntList[] dependencies;
    private final IntList[] dependents;
    private final boolean[] locked;
    private final Claim[] claims;
    private final Book[] books;
    private final Int2ObjectMap<List<DecodeError>> problems = new Int2ObjectOpenHashMap<>();
    private final Map<ResourceLocation, IntList> questsByChapter = new HashMap<>();
    private final Map<ResourceLocation, List<ResourceLocation>> chaptersByBook = new HashMap<>();
    private final Map<ResourceLocation, List<Skipped>> skippedByChapter = new HashMap<>();
    private final List<BookProblem> bookProblems = new ArrayList<>();
    private long visits;

    // skipped holds the quest files that failed to decode. Stable has one book per pack; see bookOf.
    public QuestIndex(
            Map<ResourceLocation, Book> books,
            Map<ResourceLocation, Chapter> chapters,
            Map<ResourceLocation, Quest> quests,
            List<Skipped> skipped) {
        if (books.isEmpty()) {
            throw new IllegalArgumentException("A pack without a book file gets a default book before linking");
        }
        indexes.defaultReturnValue(-1);
        ResourceLocation defaultBook = defaultBook(books.keySet());
        if (!Objects.requireNonNull(books.get(defaultBook)).experimental()) {
            for (ResourceLocation extra : books.keySet()) {
                if (!extra.equals(defaultBook)) {
                    bookProblems.add(new BookProblem(
                            extra, new DecodeError("", DecodeError.Reason.EXTRA_BOOK, defaultBook.toString())));
                }
            }
        }
        linkChapters(books, chapters);
        bookProblems.sort(Comparator.comparing(BookProblem::id));

        Set<ResourceLocation> skippedIds = new HashSet<>();
        for (Skipped quest : skipped) {
            skip(quest);
            skippedIds.add(quest.quest());
        }
        List<ResourceLocation> linked = new ArrayList<>(quests.size());
        List<Quest> linkedQuests = new ArrayList<>(quests.size());
        List<Claim> linkedClaims = new ArrayList<>(quests.size());
        List<Book> linkedBooks = new ArrayList<>(quests.size());
        for (Map.Entry<ResourceLocation, Quest> entry : quests.entrySet()) {
            visits++;
            ResourceLocation id = entry.getKey();
            ResourceLocation chapter = chapterOf(id);
            Chapter found = chapters.get(chapter);
            if (found != null) {
                indexes.put(id, linked.size());
                linked.add(id);
                linkedQuests.add(entry.getValue());
                Book book = books.getOrDefault(bookOf(found, books), Book.DEFAULT);
                Claim own = entry.getValue().claim();
                linkedClaims.add(own == null ? book.claim() : own);
                linkedBooks.add(book);
            } else {
                skip(new Skipped(
                        id,
                        entry.getValue().position(),
                        new DecodeError("", DecodeError.Reason.UNKNOWN_CHAPTER, chapter.toString())));
                skippedIds.add(id);
            }
        }

        int size = linked.size();
        this.ids = linked.toArray(ResourceLocation[]::new);
        this.quests = linkedQuests.toArray(Quest[]::new);
        this.dependencies = new IntList[size];
        this.dependents = new IntList[size];
        this.locked = new boolean[size];
        this.claims = linkedClaims.toArray(Claim[]::new);
        this.books = linkedBooks.toArray(Book[]::new);
        IntArrayList[] reverse = new IntArrayList[size];
        int[] needed = new int[size];
        for (int quest = 0; quest < size; quest++) {
            questsByChapter
                    .computeIfAbsent(chapterOf(ids[quest]), chapter -> new IntArrayList())
                    .add(quest);
            reverse[quest] = new IntArrayList();
        }
        for (int quest = 0; quest < size; quest++) {
            visits++;
            needed[quest] = linkDependencies(quest, skippedIds);
            IntList edges = dependencies[quest];
            for (int i = 0; i < edges.size(); i++) {
                visits++;
                reverse[edges.getInt(i)].add(quest);
            }
        }
        for (int quest = 0; quest < size; quest++) {
            dependents[quest] = IntLists.unmodifiable(reverse[quest]);
        }
        questsByChapter.replaceAll((chapter, members) -> IntLists.unmodifiable(members));

        boolean[] unlockable = findUnlockable(needed);
        for (int quest = 0; quest < size; quest++) {
            locked[quest] = !unlockable[quest];
        }
        markCycles(unlockable);
        problems.replaceAll((quest, found) -> List.copyOf(found));
        skippedByChapter.replaceAll((chapter, found) -> List.copyOf(found));
    }

    // Stable has one book per pack, and a mod that ships a chapter can't know the pack's book. So unless the first
    // book by id turns experimental features on, every chapter is in that book, whatever its book field names. In an
    // experimental book, a chapter is in the book it names, and nothing checks that the book exists: its quests get
    // Book.DEFAULT's settings.
    public static ResourceLocation bookOf(Chapter chapter, Map<ResourceLocation, Book> books) {
        ResourceLocation first = defaultBook(books.keySet());
        ResourceLocation named = chapter.book();
        return named == null || !Objects.requireNonNull(books.get(first)).experimental() ? first : named;
    }

    // A quest's id is its file path, and its chapter is that path minus the last segment. See docs/FORMAT.md.
    public static ResourceLocation chapterOf(ResourceLocation quest) {
        String path = quest.getPath();
        return ResourceLocation.fromNamespaceAndPath(
                quest.getNamespace(), path.substring(0, Math.max(0, path.lastIndexOf('/'))));
    }

    // The book of every chapter without a book field.
    public static ResourceLocation defaultBook(Set<ResourceLocation> books) {
        return Collections.min(books);
    }

    public int size() {
        return ids.length;
    }

    // -1 if no linked quest has this id.
    public int indexOf(ResourceLocation quest) {
        return indexes.getInt(quest);
    }

    public ResourceLocation id(int quest) {
        return ids[quest];
    }

    public Quest quest(int quest) {
        return quests[quest];
    }

    public IntList questsIn(ResourceLocation chapter) {
        return questsByChapter.getOrDefault(chapter, IntLists.emptyList());
    }

    // By order, then by id.
    public List<ResourceLocation> chaptersOf(ResourceLocation book) {
        return chaptersByBook.getOrDefault(book, List.of());
    }

    public IntList dependencies(int quest) {
        return dependencies[quest];
    }

    public IntList dependents(int quest) {
        return dependents[quest];
    }

    // True if no order of completing other quests can unlock it.
    public boolean isLocked(int quest) {
        return locked[quest];
    }

    // The quest's own claim rule, or its book's.
    public Claim claim(int quest) {
        return claims[quest];
    }

    public Book book(int quest) {
        return books[quest];
    }

    // Warnings for missing and skipped dependencies, and an error if the quest is in a dependency cycle.
    public List<DecodeError> problems(int quest) {
        return problems.getOrDefault(quest, List.of());
    }

    // Book files the loaded book leaves out, and chapters moved into it from the book they name. See bookOf.
    public List<BookProblem> bookProblems() {
        return Collections.unmodifiableList(bookProblems);
    }

    // Quest files in this chapter that aren't linked: they failed to decode, or their chapter has no file.
    public List<Skipped> skipped(ResourceLocation chapter) {
        return skippedByChapter.getOrDefault(chapter, List.of());
    }

    // Each quest and dependency edge looked at while building, so tests can check that linking stays linear.
    long visits() {
        return visits;
    }

    private void linkChapters(Map<ResourceLocation, Book> books, Map<ResourceLocation, Chapter> chapters) {
        Map<ResourceLocation, List<Map.Entry<ResourceLocation, Chapter>>> byBook = new HashMap<>();
        for (Map.Entry<ResourceLocation, Chapter> entry : chapters.entrySet()) {
            ResourceLocation book = bookOf(entry.getValue(), books);
            ResourceLocation named = entry.getValue().book();
            if (named != null && !named.equals(book)) {
                bookProblems.add(new BookProblem(
                        entry.getKey(), new DecodeError("/book", DecodeError.Reason.OTHER_BOOK, named.toString())));
            }
            byBook.computeIfAbsent(book, key -> new ArrayList<>()).add(entry);
        }
        Comparator<Map.Entry<ResourceLocation, Chapter>> byOrder =
                Comparator.<Map.Entry<ResourceLocation, Chapter>>comparingInt(
                                entry -> entry.getValue().order())
                        .thenComparing(Map.Entry::getKey);
        byBook.forEach((book, members) -> {
            members.sort(byOrder);
            chaptersByBook.put(book, members.stream().map(Map.Entry::getKey).toList());
        });
    }

    private void skip(Skipped quest) {
        skippedByChapter
                .computeIfAbsent(chapterOf(quest.quest()), chapter -> new ArrayList<>())
                .add(quest);
    }

    // Returns how many of the quest's dependencies must complete before it unlocks.
    private int linkDependencies(int quest, Set<ResourceLocation> skippedIds) {
        List<ResourceLocation> listed;
        String path;
        int needed;
        switch (quests[quest].dependencies()) {
            case Dependencies.All all -> {
                listed = all.quests();
                path = "/dependencies/";
                needed = listed.size();
            }
            case Dependencies.Any any -> {
                listed = any.quests();
                path = "/dependencies/any/";
                needed = 1;
            }
            case Dependencies.CountOf countOf -> {
                listed = countOf.quests();
                path = "/dependencies/of/";
                needed = countOf.count();
            }
        }
        IntArrayList found = new IntArrayList(listed.size());
        for (int i = 0; i < listed.size(); i++) {
            visits++;
            ResourceLocation id = listed.get(i);
            int dependency = indexes.getInt(id);
            if (dependency >= 0) {
                found.add(dependency);
            } else {
                DecodeError.Reason reason = skippedIds.contains(id)
                        ? DecodeError.Reason.SKIPPED_DEPENDENCY
                        : DecodeError.Reason.UNKNOWN_DEPENDENCY;
                addProblem(quest, new DecodeError(path + i, reason, id.toString()));
            }
        }
        dependencies[quest] = IntLists.unmodifiable(found);
        return needed;
    }

    // Unlocks quests in dependency order from those that need nothing. A missing or skipped dependency never counts,
    // so a quest that needs one stays locked, and so does every quest that needs it.
    private boolean[] findUnlockable(int[] needed) {
        boolean[] unlockable = new boolean[size()];
        int[] queue = new int[size()];
        int tail = 0;
        for (int quest = 0; quest < size(); quest++) {
            if (needed[quest] == 0) {
                queue[tail++] = quest;
            }
        }
        for (int head = 0; head < tail; head++) {
            visits++;
            int quest = queue[head];
            unlockable[quest] = true;
            IntList edges = dependents[quest];
            for (int i = 0; i < edges.size(); i++) {
                visits++;
                int dependent = edges.getInt(i);
                if (--needed[dependent] == 0) {
                    queue[tail++] = dependent;
                }
            }
        }
        return unlockable;
    }

    // Tarjan's strongly connected components over the locked quests, with an explicit stack because a chain of
    // 10,000 quests would overflow the thread's. A component of two or more quests, or one that depends on itself,
    // is a cycle.
    private void markCycles(boolean[] unlockable) {
        int size = size();
        int[] order = new int[size];
        int[] low = new int[size];
        int[] nextEdge = new int[size];
        boolean[] onStack = new boolean[size];
        boolean[] dependsOnItself = new boolean[size];
        int[] stack = new int[size];
        int[] path = new int[size];
        int stackSize = 0;
        int counter = 0;
        for (int root = 0; root < size; root++) {
            if (unlockable[root] || order[root] != 0) {
                continue;
            }
            int pathSize = 0;
            path[pathSize++] = root;
            visits++;
            order[root] = low[root] = ++counter;
            stack[stackSize++] = root;
            onStack[root] = true;
            while (pathSize > 0) {
                int quest = path[pathSize - 1];
                IntList edges = dependencies[quest];
                if (nextEdge[quest] < edges.size()) {
                    int dependency = edges.getInt(nextEdge[quest]++);
                    visits++;
                    if (unlockable[dependency]) {
                        continue;
                    }
                    if (dependency == quest) {
                        dependsOnItself[quest] = true;
                    }
                    if (order[dependency] == 0) {
                        visits++;
                        order[dependency] = low[dependency] = ++counter;
                        stack[stackSize++] = dependency;
                        onStack[dependency] = true;
                        path[pathSize++] = dependency;
                    } else if (onStack[dependency]) {
                        low[quest] = Math.min(low[quest], order[dependency]);
                    }
                    continue;
                }
                pathSize--;
                if (pathSize > 0) {
                    int parent = path[pathSize - 1];
                    low[parent] = Math.min(low[parent], low[quest]);
                }
                if (low[quest] == order[quest]) {
                    int start = stackSize;
                    do {
                        onStack[stack[--start]] = false;
                    } while (stack[start] != quest);
                    if (stackSize - start > 1 || dependsOnItself[quest]) {
                        markCycle(stack, start, stackSize);
                    }
                    stackSize = start;
                }
            }
        }
    }

    private void markCycle(int[] stack, int start, int end) {
        List<ResourceLocation> members = new ArrayList<>(end - start);
        for (int i = start; i < end; i++) {
            members.add(ids[stack[i]]);
        }
        Collections.sort(members);
        StringJoiner names = new StringJoiner(", ");
        for (ResourceLocation member : members) {
            names.add(member.toString());
        }
        DecodeError error = new DecodeError("/dependencies", DecodeError.Reason.DEPENDENCY_CYCLE, names.toString());
        for (int i = start; i < end; i++) {
            addProblem(stack[i], error);
        }
    }

    private void addProblem(int quest, DecodeError problem) {
        problems.computeIfAbsent(quest, key -> new ArrayList<>()).add(problem);
    }

    // A quest file the loader couldn't link. position is null if decoding failed before it was read.
    public record Skipped(ResourceLocation quest, Quest.@Nullable Position position, DecodeError error) {}

    // id is the book's for extra_book, and the chapter's for other_book.
    public record BookProblem(ResourceLocation id, DecodeError error) {}
}
