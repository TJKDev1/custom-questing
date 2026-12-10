package io.github.tjkdev1.customquesting.client.sync;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.network.ChapterManifest;
import io.github.tjkdev1.customquesting.network.ChapterRequest;
import io.github.tjkdev1.customquesting.network.ProgressUpdate;
import io.github.tjkdev1.customquesting.network.PublicChapter;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

// The book as the server last described it, with the chapters' public parts read from the cache or asked for. See
// docs/DESIGN.md#sync.
public final class SyncedBook {
    private static @Nullable SyncedBook current;

    private final ChapterManifest manifest;
    private final Map<ResourceLocation, Long> hashes = new HashMap<>();
    private final Set<ResourceLocation> requested = new HashSet<>();
    // By chapter, the requests sent under this manifest or an earlier one that no answer has arrived for. The server
    // answers a request from the manifest it last sent when it handles it, which can be later than the one the client
    // sent it under. Requests the server drops stay counted, so this can only overcount.
    private final Object2IntOpenHashMap<ResourceLocation> unanswered = new Object2IntOpenHashMap<>();
    // The server answers each chapter once per manifest, so a part stays here too in case its cache file can't be
    // written or read back.
    private final Map<ResourceLocation, String> received = new HashMap<>();
    private final ChapterCache cache;
    private final Consumer<ChapterRequest> send;

    public SyncedBook(ChapterManifest manifest, ChapterCache cache, Consumer<ChapterRequest> send) {
        this.manifest = manifest;
        this.cache = cache;
        this.send = send;
        for (ChapterManifest.Entry chapter : manifest.chapters()) {
            hashes.put(chapter.id(), chapter.hash());
        }
        cache.retain(hashes.values());
    }

    // Empty until the server's first manifest, which it sends on join, and again once the client leaves.
    public static Optional<SyncedBook> current() {
        return Optional.ofNullable(current);
    }

    // Each loader calls it on the client thread when the client leaves a server or a world.
    public static void disconnected() {
        current = null;
        SyncedProgress.disconnected();
    }

    static void use(SyncedBook book) {
        current = book;
    }

    // Each loader calls it on the client thread with the payloads BookSync registers.
    public static void handle(CustomPacketPayload payload) {
        switch (payload) {
            case ChapterManifest manifest -> {
                Minecraft minecraft = Minecraft.getInstance();
                ChapterCache cache = new ChapterCache(
                        minecraft
                                .gameDirectory
                                .toPath()
                                .resolve(CustomQuesting.MOD_ID)
                                .resolve("cache"),
                        serverIdentity(minecraft));
                SyncedBook book = new SyncedBook(
                        manifest,
                        cache,
                        request -> minecraft.getConnection().send(new ServerboundCustomPayloadPacket(request)));
                if (current != null) {
                    book.keepRequests(current);
                }
                use(book);
                SyncedProgress.connected(
                        open -> minecraft.getConnection().send(new ServerboundCustomPayloadPacket(open)));
            }
            case PublicChapter chapter -> {
                if (current != null) {
                    current.receive(chapter);
                }
            }
            case ProgressUpdate update -> SyncedProgress.handle(update);
            default ->
                throw new IllegalStateException(
                        "No client handler for payload " + payload.type().id());
        }
    }

    // The address the player connected to, or the folder of the world the client hosts. The client picks it, not the
    // server, so a server can't claim another server's cache and learn from the client's requests what it holds.
    private static String serverIdentity(Minecraft minecraft) {
        IntegratedServer local = minecraft.getSingleplayerServer();
        if (local != null) {
            return "world "
                    + local.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        }
        ServerData server = minecraft.getCurrentServer();
        if (server == null) {
            throw new IllegalStateException("A chapter manifest arrived with no server or world open");
        }
        return "server " + server.ip.toLowerCase(Locale.ROOT);
    }

    public ChapterManifest manifest() {
        return manifest;
    }

    // The chapter's public part if it arrived under this manifest or is cached. Otherwise asks the server for it, once
    // per manifest, and returns empty. Open it again once it arrives.
    public Optional<String> open(ResourceLocation chapter) {
        Long hash = hashes.get(chapter);
        if (hash == null) {
            throw new IllegalArgumentException("Chapter " + chapter + " isn't in the manifest");
        }
        String quests = received.get(chapter);
        if (quests != null) {
            return Optional.of(quests);
        }
        Optional<String> cached = cache.read(hash);
        if (cached.isEmpty() && requested.add(chapter)) {
            request(chapter);
        }
        return cached;
    }

    // True from the request open sends until the server's answer arrives.
    public boolean isRequested(ResourceLocation chapter) {
        return requested.contains(chapter);
    }

    private void request(ResourceLocation chapter) {
        unanswered.addTo(chapter, 1);
        send.accept(new ChapterRequest(chapter));
    }

    // Asks again for the chapters the previous manifest's requests are still waiting on, because the server drops a
    // request it handles after a reload swapped in the new book but before it sent this manifest. Keeps the count of
    // unanswered requests, because the server may instead answer one of them from this manifest or a later one, and
    // that answer is the one the client keeps: the server answers each chapter once per manifest and ignores the rest.
    // That includes chapters this manifest lacks, which a later reload can restore.
    void keepRequests(SyncedBook previous) {
        unanswered.putAll(previous.unanswered);
        for (ResourceLocation chapter : previous.requested) {
            if (hashes.containsKey(chapter) && requested.add(chapter)) {
                request(chapter);
            }
        }
    }

    // A part with no unanswered request for it is dropped, so a server can send no more parts than the client asked
    // for. So is one that doesn't match the manifest.
    public void receive(PublicChapter chapter) {
        int waiting = unanswered.getInt(chapter.chapter());
        if (waiting == 0) {
            return;
        }
        if (waiting == 1) {
            unanswered.removeInt(chapter.chapter());
        } else {
            unanswered.put(chapter.chapter(), waiting - 1);
        }
        requested.remove(chapter.chapter());
        Long expected = hashes.get(chapter.chapter());
        long hash = PublicChapter.hash(chapter.quests());
        if (expected != null && expected == hash) {
            received.put(chapter.chapter(), chapter.quests());
            cache.write(hash, chapter.quests());
        }
    }
}
