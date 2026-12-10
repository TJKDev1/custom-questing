package io.github.tjkdev1.customquesting.client.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.tjkdev1.customquesting.network.ChapterManifest;
import io.github.tjkdev1.customquesting.network.ChapterRequest;
import io.github.tjkdev1.customquesting.network.PublicChapter;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.QuestText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SyncedBookTest {
    private static final ResourceLocation START = ResourceLocation.fromNamespaceAndPath("examplepack", "start");
    private static final ResourceLocation NETHER = ResourceLocation.fromNamespaceAndPath("examplepack", "nether");
    private static final String START_QUESTS = "{\"examplepack:start/wood\":{\"title\":\"Punch a Tree\"}}";
    private static final String NETHER_QUESTS = "{\"examplepack:nether/portal\":{\"title\":\"Light a Portal\"}}";

    @TempDir
    Path root;

    private final List<ChapterRequest> sent = new ArrayList<>();

    private static ChapterManifest manifest(Map<ResourceLocation, String> chapters) {
        List<ChapterManifest.Entry> entries = new ArrayList<>();
        chapters.forEach((id, quests) -> entries.add(new ChapterManifest.Entry(
                id, new QuestText.Literal(id.getPath()), null, null, 0, PublicChapter.hash(quests))));
        return new ChapterManifest(Book.DEFAULT, entries, List.of());
    }

    private SyncedBook book(String server, Map<ResourceLocation, String> chapters) {
        return new SyncedBook(manifest(chapters), new ChapterCache(root, server), sent::add);
    }

    @Test
    void requestsOnlyChaptersWhoseHashIsNotCached() {
        SyncedBook book = book("server example.org", Map.of(START, START_QUESTS, NETHER, NETHER_QUESTS));
        book.open(START);
        book.receive(new PublicChapter(START, START_QUESTS));
        sent.clear();

        assertEquals(Optional.of(START_QUESTS), book.open(START));
        assertEquals(Optional.empty(), book.open(NETHER));
        assertEquals(List.of(new ChapterRequest(NETHER)), sent);
    }

    @Test
    void cacheOutlivesTheConnectionButNotTheServer() {
        SyncedBook first = book("server example.org", Map.of(START, START_QUESTS));
        first.open(START);
        first.receive(new PublicChapter(START, START_QUESTS));
        sent.clear();

        assertEquals(
                Optional.of(START_QUESTS),
                book("server example.org", Map.of(START, START_QUESTS)).open(START));
        assertEquals(List.of(), sent);
        assertEquals(
                Optional.empty(),
                book("server other.org", Map.of(START, START_QUESTS)).open(START));
        assertEquals(List.of(new ChapterRequest(START)), sent);
    }

    @Test
    void partThatDoesNotMatchTheManifestIsDropped() {
        SyncedBook book = book("server example.org", Map.of(START, START_QUESTS));
        book.open(START);
        book.receive(new PublicChapter(START, NETHER_QUESTS));
        book.receive(new PublicChapter(NETHER, NETHER_QUESTS));

        assertEquals(Optional.empty(), book.open(START));
        assertEquals(
                Optional.empty(), new ChapterCache(root, "server example.org").read(PublicChapter.hash(NETHER_QUESTS)));
    }

    @Test
    void partWhoseCacheWriteFailedOpensUntilTheNextManifest() throws IOException {
        String server = "server example.org";
        Files.writeString(root.resolve(HexFormat.of().toHexDigits(PublicChapter.hash(server))), "not a folder");
        SyncedBook book = book(server, Map.of(START, START_QUESTS));
        book.open(START);
        book.receive(new PublicChapter(START, START_QUESTS));
        sent.clear();

        assertEquals(Optional.of(START_QUESTS), book.open(START));
        assertEquals(List.of(), sent);
        assertEquals(Optional.empty(), book(server, Map.of(START, START_QUESTS)).open(START));
    }

    @Test
    void openingAChapterTwiceBeforeItArrivesSendsOneRequest() {
        SyncedBook book = book("server example.org", Map.of(START, START_QUESTS));
        book.open(START);
        book.open(START);

        assertEquals(List.of(new ChapterRequest(START)), sent);
    }

    // The server handles the request after a reload and answers once from the new book, which changed the chapter.
    @Test
    void requestSentBeforeAReloadIsAnsweredUnderTheNewManifest() {
        String edited = "{\"examplepack:start/wood\":{\"title\":\"Punch Two Trees\"}}";
        SyncedBook before = book("server example.org", Map.of(START, START_QUESTS, NETHER, NETHER_QUESTS));
        before.open(START);
        before.open(NETHER);
        SyncedBook after = book("server example.org", Map.of(START, edited));
        after.keepRequests(before);
        after.receive(new PublicChapter(START, edited));

        assertEquals(Optional.of(edited), after.open(START));
        assertEquals(List.of(new ChapterRequest(START), new ChapterRequest(NETHER), new ChapterRequest(START)), sent);
    }

    // The server handled the request after a /reload swapped in the new book and before it sent the new manifest, so
    // it sent nothing; the client asks once more under the new manifest.
    @Test
    void requestSentBeforeAReloadIsSentOnceMoreUnderTheNewManifest() {
        SyncedBook before = book("server example.org", Map.of(START, START_QUESTS));
        before.open(START);
        SyncedBook after = book("server example.org", Map.of(START, START_QUESTS));
        after.keepRequests(before);

        assertEquals(Optional.empty(), after.open(START));
        assertEquals(List.of(new ChapterRequest(START), new ChapterRequest(START)), sent);
        after.receive(new PublicChapter(START, START_QUESTS));
        assertEquals(Optional.of(START_QUESTS), after.open(START));
    }

    // Two reloads change the chapter while a request for it is in flight. The server answers the first request from
    // the second manifest and the second request from the third.
    @Test
    void requestStillInFlightAfterTwoReloadsIsAnsweredUnderTheLastManifest() {
        String second = "{\"examplepack:start/wood\":{\"title\":\"Punch Two Trees\"}}";
        String third = "{\"examplepack:start/wood\":{\"title\":\"Punch Three Trees\"}}";
        SyncedBook first = book("server example.org", Map.of(START, START_QUESTS));
        first.open(START);
        SyncedBook afterOne = book("server example.org", Map.of(START, second));
        afterOne.keepRequests(first);
        afterOne.receive(new PublicChapter(START, second));
        SyncedBook afterTwo = book("server example.org", Map.of(START, third));
        afterTwo.keepRequests(afterOne);
        afterTwo.receive(new PublicChapter(START, third));

        assertEquals(Optional.of(third), afterTwo.open(START));
        assertEquals(List.of(new ChapterRequest(START), new ChapterRequest(START)), sent);
    }

    // One reload removes the chapter and the next restores it while a request for it is in flight. The server answers
    // the request from the third manifest.
    @Test
    void requestStillInFlightAfterAReloadRemovesAndRestoresTheChapterIsAnswered() {
        SyncedBook first = book("server example.org", Map.of(START, START_QUESTS));
        first.open(START);
        SyncedBook withoutStart = book("server example.org", Map.of(NETHER, NETHER_QUESTS));
        withoutStart.keepRequests(first);
        SyncedBook restored = book("server example.org", Map.of(START, START_QUESTS, NETHER, NETHER_QUESTS));
        restored.keepRequests(withoutStart);
        restored.receive(new PublicChapter(START, START_QUESTS));

        assertEquals(Optional.of(START_QUESTS), restored.open(START));
        assertEquals(List.of(new ChapterRequest(START)), sent);
    }

    @Test
    void partTheClientDidNotAskForIsDropped() {
        SyncedBook book = book("server example.org", Map.of(START, START_QUESTS));
        book.receive(new PublicChapter(START, START_QUESTS));

        assertEquals(Optional.empty(), book.open(START));
        book.receive(new PublicChapter(START, START_QUESTS));
        book.receive(new PublicChapter(START, START_QUESTS));
        assertEquals(List.of(new ChapterRequest(START)), sent);
        assertEquals(Optional.of(START_QUESTS), book.open(START));
    }

    @Test
    void newManifestDeletesTheServersChaptersItNoLongerLists() throws IOException {
        SyncedBook before = book("server example.org", Map.of(START, START_QUESTS, NETHER, NETHER_QUESTS));
        before.open(START);
        before.receive(new PublicChapter(START, START_QUESTS));
        before.open(NETHER);
        before.receive(new PublicChapter(NETHER, NETHER_QUESTS));
        ChapterCache other = new ChapterCache(root, "server other.org");
        other.write(PublicChapter.hash(NETHER_QUESTS), NETHER_QUESTS);

        book("server example.org", Map.of(START, START_QUESTS));

        ChapterCache cache = new ChapterCache(root, "server example.org");
        assertEquals(Optional.of(START_QUESTS), cache.read(PublicChapter.hash(START_QUESTS)));
        assertEquals(Optional.empty(), cache.read(PublicChapter.hash(NETHER_QUESTS)));
        assertEquals(Optional.of(NETHER_QUESTS), other.read(PublicChapter.hash(NETHER_QUESTS)));
        try (Stream<Path> files = Files.walk(root)) {
            assertEquals(2, files.filter(Files::isRegularFile).count());
        }
    }

    @Test
    void editedChapterKeepsOnlyItsNewVersionOnDisk() throws IOException {
        String edited = "{\"examplepack:start/wood\":{\"title\":\"Punch Two Trees\"}}";
        SyncedBook before = book("server example.org", Map.of(START, START_QUESTS));
        before.open(START);
        before.receive(new PublicChapter(START, START_QUESTS));
        SyncedBook after = book("server example.org", Map.of(START, edited));
        after.open(START);
        after.receive(new PublicChapter(START, edited));

        ChapterCache cache = new ChapterCache(root, "server example.org");
        assertEquals(Optional.empty(), cache.read(PublicChapter.hash(START_QUESTS)));
        assertEquals(Optional.of(edited), cache.read(PublicChapter.hash(edited)));
        try (Stream<Path> files = Files.walk(root)) {
            assertEquals(1, files.filter(Files::isRegularFile).count());
        }
    }

    @Test
    void bookIsGoneAfterTheClientLeaves() {
        SyncedBook book = book("server example.org", Map.of(START, START_QUESTS));
        SyncedBook.use(book);
        book.open(START);

        SyncedBook.disconnected();
        SyncedBook.handle(new PublicChapter(START, START_QUESTS));

        assertEquals(Optional.empty(), SyncedBook.current());
        assertEquals(
                Optional.empty(), new ChapterCache(root, "server example.org").read(PublicChapter.hash(START_QUESTS)));
    }

    @Test
    void cachedFileWhoseTextChangedReadsAsMissing() throws IOException {
        ChapterCache cache = new ChapterCache(root, "server example.org");
        long hash = PublicChapter.hash(START_QUESTS);
        cache.write(hash, START_QUESTS);
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                Files.writeString(file, START_QUESTS.substring(0, 10));
            }
        }

        assertEquals(Optional.empty(), cache.read(hash));
    }

    @Test
    void openingAChapterTheManifestLacksIsABug() {
        SyncedBook book = book("server example.org", Map.of(START, START_QUESTS));
        assertThrows(IllegalArgumentException.class, () -> book.open(NETHER));
    }

    @Test
    void manifestIsTheOneTheServerSent() {
        ChapterManifest manifest = manifest(Map.of(START, START_QUESTS));
        assertEquals(manifest, new SyncedBook(manifest, new ChapterCache(root, "s"), sent::add).manifest());
    }
}
