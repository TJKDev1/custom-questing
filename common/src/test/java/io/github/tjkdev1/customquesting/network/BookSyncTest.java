package io.github.tjkdev1.customquesting.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class BookSyncTest {
    private static final RegistryOps<?> NO_REGISTRIES =
            HolderLookup.Provider.create(Stream.empty()).createSerializationContext(JsonOps.INSTANCE);
    private static final UUID PLAYER = UUID.randomUUID();
    private static final Codec<Quest> QUEST = Quest.codec(new TypeRegistry<>(), new TypeRegistry<>(), false);
    private static final ResourceLocation BOOK = id("main");
    private static final String[] ICONS = {
        "minecraft:iron_ingot", "minecraft:diamond", "minecraft:oak_log", "minecraft:redstone", "minecraft:ender_pearl"
    };

    private Book book = decode(Book.CODEC, "{\"format\": 1}");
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

    private void quest(String path, String fields) {
        quests.put(id(path), decode(QUEST, "{\"title\": \"" + path + "\", \"position\": [3, 4]" + fields + "}"));
    }

    private BookSync build(Codec<Quest> codec, BookSync previous, Set<ResourceLocation> changed) {
        QuestIndex index = new QuestIndex(Map.of(BOOK, book), chapters, quests, skipped);
        return BookSync.build(book, index.chaptersOf(BOOK), chapters, index, codec, NO_REGISTRIES, previous, changed);
    }

    private BookSync build(BookSync previous, Set<ResourceLocation> changed) {
        return build(QUEST, previous, changed);
    }

    private BookSync build() {
        return build(BookSync.EMPTY, chapters.keySet());
    }

    private static String part(BookSync sync, String chapter) {
        return Objects.requireNonNull(sync.part(id(chapter))).quests();
    }

    private static Map<ResourceLocation, Long> hashes(BookSync sync) {
        Map<ResourceLocation, Long> hashes = new HashMap<>();
        sync.manifest(false).chapters().forEach(chapter -> hashes.put(chapter.id(), chapter.hash()));
        return hashes;
    }

    private static int bytes(ChapterManifest manifest) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        ChapterManifest.STREAM_CODEC.encode(buffer, manifest);
        return buffer.readableBytes();
    }

    // Titles, icons and groups as a pack author might write them; ids and hashes as the loader makes them.
    @Test
    void manifestOfAGenerated200ChapterBookIsUnder20Kilobytes() {
        book = decode(
                Book.CODEC,
                "{\"format\": 1, \"theme\": \"examplepack:dark\", \"chapter_groups\": [{\"id\": \"tech\", \"title\":"
                        + " \"Technology\", \"icon\": \"minecraft:redstone\"}, {\"id\": \"magic\", \"title\":"
                        + " \"Magic\", \"icon\": \"minecraft:enchanted_book\"}]}");
        for (int chapter = 0; chapter < 200; chapter++) {
            String path = "chapter_" + chapter;
            chapters.put(
                    id(path),
                    decode(
                            Chapter.CODEC,
                            "{\"format\": 1, \"order\": " + chapter + ", \"title\": \"Chapter " + chapter
                                    + ": Getting Started\", \"icon\": \"" + ICONS[chapter % ICONS.length]
                                    + "\", \"group\": \"" + (chapter % 2 == 0 ? "tech" : "magic") + "\"}"));
            for (int quest = 0; quest < 50; quest++) {
                quest(path + "/quest_" + quest, "");
            }
        }
        BookSync sync = build();

        assertEquals(200, sync.manifest(false).chapters().size());
        int bytes = bytes(sync.manifest(false));
        assertTrue(bytes < 20 * 1024, "The manifest takes " + bytes + " bytes");
    }

    @Test
    void manifestListsTheChaptersInOrderWithTheirFields() {
        chapter("start", ", \"order\": 2, \"icon\": \"minecraft:oak_log\", \"group\": \"basics\"");
        chapter("nether", ", \"order\": 1");
        ChapterManifest manifest = build().manifest(false);

        assertEquals(book, manifest.book());
        assertEquals(
                List.of(id("nether"), id("start")),
                manifest.chapters().stream().map(ChapterManifest.Entry::id).toList());
        ChapterManifest.Entry start = manifest.chapters().get(1);
        assertEquals("start", start.title().toComponent().getString());
        assertEquals(ResourceLocation.withDefaultNamespace("oak_log"), start.icon());
        assertEquals("basics", start.group());
        assertEquals(2, start.order());
    }

    @Test
    void publicPartHasVisibleAndLockedQuestsWithoutNotes() {
        chapter("start", "");
        quest("start/visible", ", \"notes\": \"Rewrite this one\"");
        quest("start/locked", ", \"visibility\": \"locked\"");
        quest("start/hidden", ", \"visibility\": \"hidden\"");
        quest("start/secret", ", \"visibility\": \"secret\"");
        BookSync sync = build();

        JsonObject part = JsonParser.parseString(part(sync, "start")).getAsJsonObject();
        assertEquals(Set.of("examplepack:start/visible", "examplepack:start/locked"), part.keySet());
        Quest visible = decode(QUEST, part.get("examplepack:start/visible").toString());
        assertEquals(decode(QUEST, "{\"title\": \"start/visible\", \"position\": [3, 4]}"), visible);
        assertEquals(PublicChapter.hash(part(sync, "start")), hashes(sync).get(id("start")));
    }

    @Test
    void theSameQuestsGiveTheSameHashOnEveryLoad() {
        chapter("start", "");
        for (int quest = 0; quest < 20; quest++) {
            quest("start/quest_" + quest, "");
        }
        assertEquals(hashes(build()), hashes(build()));
    }

    @Test
    void onlyTheChangedChapterIsEncodedAgain() {
        chapter("start", "");
        chapter("nether", "");
        quest("start/wood", "");
        quest("nether/portal", "");
        BookSync before = build();
        quest("start/wood", ", \"subtitle\": \"Punch a tree\"");
        BookSync after = build(before, Set.of(id("start")));

        assertSame(Objects.requireNonNull(before.part(id("nether"))), Objects.requireNonNull(after.part(id("nether"))));
        assertEquals(hashes(before).get(id("nether")), hashes(after).get(id("nether")));
        assertNotEquals(hashes(before).get(id("start")), hashes(after).get(id("start")));
        assertTrue(part(after, "start").contains("Punch a tree"));
    }

    @Test
    void onlyOperatorsGetTheChaptersErrorsAndWarnings() {
        chapter("start", "");
        quest("start/iron", ", \"dependencies\": [\"examplepack:start/missing\"]");
        DecodeError broken = new DecodeError("/title", DecodeError.Reason.MISSING_FIELD, "");
        skipped.add(new QuestIndex.Skipped(id("start/broken"), null, broken));
        BookSync sync = build();

        assertEquals(List.of(), sync.manifest(false).problems());
        assertEquals(
                List.of(
                        new ChapterManifest.Problem(
                                id("start/iron"),
                                new Quest.Position(3, 4),
                                new DecodeError(
                                        "/dependencies/0",
                                        DecodeError.Reason.UNKNOWN_DEPENDENCY,
                                        "examplepack:start/missing")),
                        new ChapterManifest.Problem(id("start/broken"), null, broken)),
                sync.manifest(true).problems());
    }

    @Test
    void manifestDecodesToWhatWasEncoded() {
        chapter("start", ", \"icon\": \"minecraft:oak_log\", \"group\": \"basics\"");
        chapter("nether", "");
        quest("start/iron", ", \"dependencies\": [\"examplepack:start/missing\"]");
        skipped.add(new QuestIndex.Skipped(
                id("start/broken"), null, new DecodeError("", DecodeError.Reason.INVALID_VALUE, "Not an object")));
        ChapterManifest manifest = build().manifest(true);

        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        ChapterManifest.STREAM_CODEC.encode(buffer, manifest);
        assertEquals(manifest, ChapterManifest.STREAM_CODEC.decode(buffer));
        assertEquals(0, buffer.readableBytes());
    }

    // Each quest in a 1,000-quest cycle names all 1,000 in its error.
    @Test
    void operatorManifestOfALongDependencyCycleIsCutToFitAPayload() {
        chapter("start", "");
        for (int quest = 0; quest < 1000; quest++) {
            quest(
                    "start/quest_" + quest,
                    ", \"dependencies\": [\"examplepack:start/quest_" + (quest + 1) % 1000 + "\"]");
        }
        ChapterManifest manifest = build().manifest(true);

        assertEquals(ChapterManifest.MAX_PROBLEMS, manifest.problems().size());
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        ChapterManifest.STREAM_CODEC.encode(buffer, manifest);
        assertTrue(buffer.readableBytes() < 1024 * 1024, "The manifest takes " + buffer.readableBytes() + " bytes");
        for (ChapterManifest.Problem problem :
                ChapterManifest.STREAM_CODEC.decode(buffer).problems()) {
            assertEquals(DecodeError.Reason.DEPENDENCY_CYCLE, problem.error().reason());
            assertEquals(ChapterManifest.MAX_TEXT, problem.error().value().length());
            assertTrue(problem.error().value().endsWith("\u2026"));
        }
    }

    @Test
    void longErrorTextIsCutWithoutSplittingASurrogatePair() {
        chapter("start", "");
        String path = "/" + "a".repeat(ChapterManifest.MAX_TEXT - 3) + "\uD834\uDD1E" + "b".repeat(40_000);
        skipped.add(new QuestIndex.Skipped(
                id("start/broken"), null, new DecodeError(path, DecodeError.Reason.INVALID_VALUE, "x".repeat(40_000))));
        ChapterManifest manifest = build().manifest(true);

        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        ChapterManifest.STREAM_CODEC.encode(buffer, manifest);
        DecodeError error = ChapterManifest.STREAM_CODEC
                .decode(buffer)
                .problems()
                .getFirst()
                .error();
        assertEquals(path.substring(0, ChapterManifest.MAX_TEXT - 2) + "\u2026", error.path());
        assertEquals("x".repeat(ChapterManifest.MAX_TEXT - 1) + "\u2026", error.value());
    }

    @Test
    void chapterTooLargeForAPayloadIsSentEmptyWithAnErrorForOperators() {
        chapter("start", "");
        chapter("nether", "");
        quest("nether/portal", "");
        String description = "Mine it. ".repeat(1_000);
        for (int quest = 0; quest < 40; quest++) {
            quest("start/quest_" + quest, ", \"description\": \"" + description + "\"");
        }
        BookSync sync = build();

        assertEquals("{}", part(sync, "start"));
        assertTrue(part(sync, "nether").contains("examplepack:nether/portal"));
        assertEquals(PublicChapter.hash("{}"), hashes(sync).get(id("start")));
        ChapterManifest.Problem problem = sync.manifest(true).problems().getFirst();
        assertEquals(id("start"), problem.quest());
        assertEquals(DecodeError.Reason.CHAPTER_TOO_LARGE, problem.error().reason());
        assertTrue(Integer.parseInt(problem.error().value()) > PublicChapter.MAX_LENGTH);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        PublicChapter.STREAM_CODEC.encode(buffer, Objects.requireNonNull(sync.part(id("start"))));
    }

    @Test
    void chapterTooLargeKeepsItsErrorWhenAnotherChapterChanges() {
        chapter("start", "");
        chapter("nether", "");
        for (int quest = 0; quest < 40; quest++) {
            quest("start/quest_" + quest, ", \"description\": \"" + "Mine it. ".repeat(1_000) + "\"");
        }
        BookSync after = build(build(), Set.of(id("nether")));

        assertEquals(
                List.of(DecodeError.Reason.CHAPTER_TOO_LARGE),
                after.manifest(true).problems().stream()
                        .map(problem -> problem.error().reason())
                        .toList());
    }

    @Test
    void questThatFailsToEncodeIsLeftOutWithAnErrorForOperators() {
        chapter("start", "");
        chapter("nether", "");
        quest("start/wood", "");
        quest("start/broken", "");
        quest("nether/portal", "");
        Quest broken = quests.get(id("start/broken"));
        Codec<Quest> failsOnBroken = QUEST.flatComapMap(
                quest -> quest,
                quest -> quest.equals(broken) ? DataResult.error(() -> "Can't encode it") : DataResult.success(quest));
        BookSync sync = build(failsOnBroken, BookSync.EMPTY, chapters.keySet());

        JsonObject part = JsonParser.parseString(part(sync, "start")).getAsJsonObject();
        assertEquals(Set.of("examplepack:start/wood"), part.keySet());
        assertTrue(part(sync, "nether").contains("examplepack:nether/portal"));
        assertEquals(PublicChapter.hash(part(sync, "start")), hashes(sync).get(id("start")));
        assertEquals(List.of(), sync.manifest(false).problems());
        List<ChapterManifest.Problem> problems = List.of(new ChapterManifest.Problem(
                id("start/broken"),
                new Quest.Position(3, 4),
                new DecodeError("", DecodeError.Reason.INVALID_VALUE, "Can't encode it")));
        assertEquals(problems, sync.manifest(true).problems());
        assertEquals(
                problems,
                build(failsOnBroken, sync, Set.of(id("nether"))).manifest(true).problems());
    }

    @Test
    void requestForAChapterTheBookLacksGetsNoAnswer() {
        chapter("start", "");
        BookSync sync = build();
        sync.manifestFor(PLAYER, false);
        assertNull(sync.answer(PLAYER, id("removed")));
    }

    @Test
    void eachChapterIsSentOncePerManifest() {
        chapter("start", "");
        BookSync sync = build();
        PublicChapter start = sync.part(id("start"));

        assertNull(sync.answer(PLAYER, id("start")));
        sync.manifestFor(PLAYER, false);
        assertSame(start, sync.answer(PLAYER, id("start")));
        assertNull(sync.answer(PLAYER, id("start")));
        assertNull(sync.answer(UUID.randomUUID(), id("start")));
        sync.manifestFor(PLAYER, true);
        assertSame(start, sync.answer(PLAYER, id("start")));
        sync.loggedOut(PLAYER);
        assertNull(sync.answer(PLAYER, id("start")));
    }
}
