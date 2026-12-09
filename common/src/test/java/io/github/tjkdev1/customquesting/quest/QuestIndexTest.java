package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class QuestIndexTest {
    private static final Codec<Quest> QUEST = Quest.codec(new TypeRegistry<>(), new TypeRegistry<>(), false);
    private static final ResourceLocation BOOK = id("main");

    private final Map<ResourceLocation, Book> books =
            new HashMap<>(Map.of(BOOK, decode(Book.CODEC, "{\"format\": 1}")));
    private final Map<ResourceLocation, Chapter> chapters = new HashMap<>();
    private final Map<ResourceLocation, Quest> quests = new HashMap<>();
    private final List<QuestIndex.Skipped> skipped = new ArrayList<>();

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("examplepack", path);
    }

    private static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private void chapter(String path, String fields) {
        chapters.put(id(path), decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"" + path + "\"" + fields + "}"));
    }

    private void quest(String path, String dependencies) {
        quests.put(
                id(path),
                decode(
                        QUEST,
                        "{\"title\": \"" + path + "\", \"position\": [3, 4], \"dependencies\": " + dependencies + "}"));
    }

    private QuestIndex build() {
        return new QuestIndex(books, chapters, quests, skipped);
    }

    private static List<ResourceLocation> ids(QuestIndex index, IntList quests) {
        return quests.intStream().mapToObj(index::id).sorted().toList();
    }

    @Test
    void looksUpQuestsByIdAndChapter() {
        chapter("start", "");
        chapter("nether", "");
        quest("start/wood", "[]");
        quest("start/iron", "[]");
        quest("nether/portal", "[]");
        QuestIndex index = build();

        assertEquals(3, index.size());
        int iron = index.indexOf(id("start/iron"));
        assertEquals(id("start/iron"), index.id(iron));
        assertEquals(quests.get(id("start/iron")), index.quest(iron));
        assertEquals(-1, index.indexOf(id("start/gold")));
        assertEquals(List.of(id("start/iron"), id("start/wood")), ids(index, index.questsIn(id("start"))));
        assertEquals(List.of(id("nether/portal")), ids(index, index.questsIn(id("nether"))));
        assertEquals(List.of(), ids(index, index.questsIn(id("end"))));
    }

    @Test
    void questClaimOverridesItsBooksClaim() {
        books.put(id("zauto"), decode(Book.CODEC, "{\"format\": 1, \"claim\": \"auto\"}"));
        chapter("start", "");
        chapter("auto", ", \"book\": \"examplepack:zauto\"");
        chapter("lost", ", \"book\": \"examplepack:missing\"");
        quests.put(id("start/default"), decode(QUEST, "{\"title\": \"T\"}"));
        quests.put(id("start/own"), decode(QUEST, "{\"title\": \"T\", \"claim\": \"auto\"}"));
        quests.put(id("auto/default"), decode(QUEST, "{\"title\": \"T\"}"));
        quests.put(id("auto/own"), decode(QUEST, "{\"title\": \"T\", \"claim\": \"manual\"}"));
        quests.put(id("lost/default"), decode(QUEST, "{\"title\": \"T\"}"));
        QuestIndex index = build();

        assertEquals(Claim.MANUAL, index.claim(index.indexOf(id("start/default"))));
        assertEquals(Claim.AUTO, index.claim(index.indexOf(id("start/own"))));
        assertEquals(Claim.AUTO, index.claim(index.indexOf(id("auto/default"))));
        assertEquals(Claim.MANUAL, index.claim(index.indexOf(id("auto/own"))));
        assertEquals(Claim.MANUAL, index.claim(index.indexOf(id("lost/default"))));
    }

    @Test
    void chapterOfAQuestIsItsIdWithoutTheLastSegment() {
        assertEquals(id("deep/folder"), QuestIndex.chapterOf(id("deep/folder/quest")));
        assertEquals(id(""), QuestIndex.chapterOf(id("quest")));
    }

    @Test
    void listsChaptersOfABookByOrderThenId() {
        books.put(id("other"), decode(Book.CODEC, "{\"format\": 1}"));
        chapter("late", ", \"order\": 5");
        chapter("b_early", ", \"order\": -1");
        chapter("a_middle", "");
        chapter("c_middle", "");
        chapter("elsewhere", ", \"book\": \"examplepack:other\"");
        QuestIndex index = build();

        assertEquals(List.of(id("b_early"), id("a_middle"), id("c_middle"), id("late")), index.chaptersOf(BOOK));
        assertEquals(List.of(id("elsewhere")), index.chaptersOf(id("other")));
        assertEquals(List.of(), index.chaptersOf(id("none")));
    }

    @Test
    void packWithoutABookIsRejected() {
        books.clear();
        assertThrows(IllegalArgumentException.class, this::build);
    }

    @Test
    void linksForwardAndReverseEdges() {
        chapter("start", "");
        quest("start/wood", "[]");
        quest("start/stone", "[\"examplepack:start/wood\"]");
        quest("start/iron", "{\"any\": [\"examplepack:start/wood\", \"examplepack:start/stone\"]}");
        QuestIndex index = build();

        int wood = index.indexOf(id("start/wood"));
        int stone = index.indexOf(id("start/stone"));
        int iron = index.indexOf(id("start/iron"));
        assertEquals(List.of(), ids(index, index.dependencies(wood)));
        assertEquals(List.of(id("start/wood")), ids(index, index.dependencies(stone)));
        assertEquals(List.of(id("start/stone"), id("start/wood")), ids(index, index.dependencies(iron)));
        assertEquals(List.of(id("start/iron"), id("start/stone")), ids(index, index.dependents(wood)));
        assertEquals(List.of(id("start/iron")), ids(index, index.dependents(stone)));
        assertEquals(List.of(), ids(index, index.dependents(iron)));
        for (int quest = 0; quest < index.size(); quest++) {
            assertFalse(index.isLocked(quest));
            assertEquals(List.of(), index.problems(quest));
        }
    }

    @Test
    void questWhoseChapterHasNoFileIsSkippedAtItsPosition() {
        chapter("start", "");
        quest("start/wood", "[]");
        quest("missing/iron", "[]");
        quest("loose", "[]");
        QuestIndex index = build();

        assertEquals(-1, index.indexOf(id("missing/iron")));
        assertEquals(
                List.of(new QuestIndex.Skipped(
                        id("missing/iron"),
                        new Quest.Position(3, 4),
                        new DecodeError("", DecodeError.Reason.UNKNOWN_CHAPTER, "examplepack:missing"))),
                index.skipped(id("missing")));
        assertEquals(
                List.of(new QuestIndex.Skipped(
                        id("loose"),
                        new Quest.Position(3, 4),
                        new DecodeError("", DecodeError.Reason.UNKNOWN_CHAPTER, "examplepack:"))),
                index.skipped(id("")));
        assertEquals(List.of(), index.skipped(id("start")));
    }

    @Test
    void skippedFileIsListedUnderItsChapterWithOrWithoutAPosition() {
        chapter("start", "");
        var atPosition = new QuestIndex.Skipped(
                id("start/iron"),
                new Quest.Position(1, 2),
                new DecodeError("/tasks/0/type", DecodeError.Reason.UNKNOWN_TYPE, "examplepack:nope"));
        var withoutPosition = new QuestIndex.Skipped(
                id("start/gold"), null, new DecodeError("", DecodeError.Reason.INVALID_VALUE, "Not a JSON object"));
        skipped.add(atPosition);
        skipped.add(withoutPosition);
        QuestIndex index = build();

        assertEquals(0, index.size());
        assertEquals(List.of(atPosition, withoutPosition), index.skipped(id("start")));
    }

    @Test
    void missingDependencyLocksTheDependentWithAWarning() {
        chapter("start", "");
        quest("start/wood", "[]");
        quest("start/iron", "[\"examplepack:start/wood\", \"examplepack:start/missing\"]");
        QuestIndex index = build();

        int iron = index.indexOf(id("start/iron"));
        assertTrue(index.isLocked(iron));
        assertFalse(index.isLocked(index.indexOf(id("start/wood"))));
        assertEquals(List.of(id("start/wood")), ids(index, index.dependencies(iron)));
        assertEquals(
                List.of(new DecodeError(
                        "/dependencies/1", DecodeError.Reason.UNKNOWN_DEPENDENCY, "examplepack:start/missing")),
                index.problems(iron));
    }

    @Test
    void skippedDependencyLocksTheDependentWithAWarning() {
        chapter("start", "");
        skipped.add(new QuestIndex.Skipped(
                id("start/wood"), null, new DecodeError("/title", DecodeError.Reason.MISSING_FIELD, "")));
        quest("lost/stone", "[]");
        quest("start/iron", "{\"count\": 1, \"of\": [\"examplepack:start/wood\"]}");
        quest("start/gold", "{\"any\": [\"examplepack:lost/stone\"]}");
        QuestIndex index = build();

        int iron = index.indexOf(id("start/iron"));
        int gold = index.indexOf(id("start/gold"));
        assertTrue(index.isLocked(iron));
        assertTrue(index.isLocked(gold));
        assertEquals(
                List.of(new DecodeError(
                        "/dependencies/of/0", DecodeError.Reason.SKIPPED_DEPENDENCY, "examplepack:start/wood")),
                index.problems(iron));
        assertEquals(
                List.of(new DecodeError(
                        "/dependencies/any/0", DecodeError.Reason.SKIPPED_DEPENDENCY, "examplepack:lost/stone")),
                index.problems(gold));
    }

    @Test
    void missingDependencyDoesNotLockAQuestThatCanUnlockAnotherWay() {
        chapter("start", "");
        quest("start/wood", "[]");
        quest("start/iron", "{\"any\": [\"examplepack:start/missing\", \"examplepack:start/wood\"]}");
        quest("start/gold", "{\"count\": 1, \"of\": [\"examplepack:start/missing\", \"examplepack:start/wood\"]}");
        QuestIndex index = build();

        assertFalse(index.isLocked(index.indexOf(id("start/iron"))));
        assertFalse(index.isLocked(index.indexOf(id("start/gold"))));
        assertEquals(1, index.problems(index.indexOf(id("start/iron"))).size());
    }

    @Test
    void questsThatNeedALockedQuestAreLockedWithoutAWarning() {
        chapter("start", "");
        quest("start/iron", "[\"examplepack:start/missing\"]");
        quest("start/gold", "[\"examplepack:start/iron\"]");
        quest("start/diamond", "{\"count\": 2, \"of\": [\"examplepack:start/gold\", \"examplepack:start/coal\"]}");
        quest("start/coal", "[]");
        QuestIndex index = build();

        int gold = index.indexOf(id("start/gold"));
        int diamond = index.indexOf(id("start/diamond"));
        assertTrue(index.isLocked(gold));
        assertTrue(index.isLocked(diamond));
        assertEquals(List.of(), index.problems(gold));
        assertEquals(List.of(), index.problems(diamond));
    }

    @Test
    void cycleMarksEveryQuestInItAsAnErrorNamingTheCycle() {
        chapter("start", "");
        quest("start/a", "[\"examplepack:start/c\"]");
        quest("start/b", "[\"examplepack:start/a\"]");
        quest("start/c", "{\"any\": [\"examplepack:start/b\", \"examplepack:start/missing\"]}");
        quest("start/after", "[\"examplepack:start/c\"]");
        quest("start/self", "[\"examplepack:start/self\"]");
        QuestIndex index = build();

        var cycle = new DecodeError(
                "/dependencies",
                DecodeError.Reason.DEPENDENCY_CYCLE,
                "examplepack:start/a, examplepack:start/b, examplepack:start/c");
        assertEquals(List.of(cycle), index.problems(index.indexOf(id("start/a"))));
        assertEquals(List.of(cycle), index.problems(index.indexOf(id("start/b"))));
        assertEquals(
                List.of(
                        new DecodeError(
                                "/dependencies/any/1",
                                DecodeError.Reason.UNKNOWN_DEPENDENCY,
                                "examplepack:start/missing"),
                        cycle),
                index.problems(index.indexOf(id("start/c"))));
        assertEquals(
                List.of(new DecodeError(
                        "/dependencies", DecodeError.Reason.DEPENDENCY_CYCLE, "examplepack:start/self")),
                index.problems(index.indexOf(id("start/self"))));
        int after = index.indexOf(id("start/after"));
        assertTrue(index.isLocked(after));
        assertEquals(List.of(), index.problems(after));
        for (String quest : List.of("a", "b", "c", "self")) {
            assertTrue(index.isLocked(index.indexOf(id("start/" + quest))), quest);
        }
    }

    @Test
    void cycleWithAWayInIsNotAnError() {
        chapter("start", "");
        quest("start/wood", "[]");
        quest("start/a", "{\"any\": [\"examplepack:start/b\", \"examplepack:start/wood\"]}");
        quest("start/b", "[\"examplepack:start/a\"]");
        QuestIndex index = build();

        for (int quest = 0; quest < index.size(); quest++) {
            assertFalse(index.isLocked(quest));
            assertEquals(List.of(), index.problems(quest));
        }
    }

    @Test
    void buildingTenThousandQuestsVisitsEachQuestAndEdgeABoundedNumberOfTimes() {
        // A chain behind a missing quest, so every quest is locked and the cycle search walks all of it.
        int chapterCount = 200;
        int perChapter = 50;
        int edges = 0;
        for (int c = 0; c < chapterCount; c++) {
            chapter("c" + c, "");
            for (int q = 0; q < perChapter; q++) {
                int n = c * perChapter + q;
                List<String> dependencies = new ArrayList<>();
                dependencies.add(n == 0 ? "examplepack:missing/quest" : questPath(n - 1, perChapter));
                if (n >= perChapter) {
                    dependencies.add(questPath(n - perChapter, perChapter));
                }
                edges += dependencies.size();
                quest(questPath(n, perChapter).substring("examplepack:".length()), toJson(dependencies));
            }
        }
        QuestIndex index = build();

        int questCount = chapterCount * perChapter;
        assertEquals(questCount, index.size());
        for (int quest = 0; quest < questCount; quest++) {
            assertTrue(index.isLocked(quest));
        }
        long visits = index.visits();
        assertTrue(visits >= questCount + edges, () -> visits + " visits");
        assertTrue(visits <= 4L * (questCount + edges), () -> visits + " visits");
    }

    private static String questPath(int n, int perChapter) {
        return "examplepack:c" + (n / perChapter) + "/q" + (n % perChapter);
    }

    private static String toJson(List<String> ids) {
        return ids.stream().map(id -> "\"" + id + "\"").toList().toString();
    }
}
