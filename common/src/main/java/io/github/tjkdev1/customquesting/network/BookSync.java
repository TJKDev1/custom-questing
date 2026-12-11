package io.github.tjkdev1.customquesting.network;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.HotPath;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.Visibility;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.commands.Commands;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// What players get of the loaded book: the manifest, and each chapter's public part, encoded and hashed once per load
// instead of per player. See docs/DESIGN.md#sync.
public final class BookSync {
    public static final BookSync EMPTY = new BookSync(Book.DEFAULT, List.of(), List.of(), Map.of());
    private static final Logger LOGGER = LoggerFactory.getLogger(BookSync.class);
    private static final String EMPTY_PART = "{}";
    private static final Codec<Map<ResourceLocation, Dynamic<?>>> PART =
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.PASSTHROUGH);

    private final ChapterManifest manifest;
    private final ChapterManifest operatorManifest;
    private final Map<ResourceLocation, Part> parts;
    // Each chapter's position in the manifest, and its public part at that position.
    private final Object2IntOpenHashMap<ResourceLocation> positions = new Object2IntOpenHashMap<>();
    private final PublicChapter[] payloads;
    // By player, the chapters sent since their last manifest. The client asks for a chapter once per manifest, so the
    // server answers once, and a client can't make it send the same part again and again. Used on the server thread.
    private final Map<UUID, boolean[]> sent = new HashMap<>();

    private BookSync(
            Book book,
            List<ChapterManifest.Entry> chapters,
            List<ChapterManifest.Problem> problems,
            Map<ResourceLocation, Part> parts) {
        this.manifest = new ChapterManifest(book, chapters, List.of());
        this.operatorManifest = new ChapterManifest(book, chapters, problems);
        this.parts = parts;
        this.payloads = new PublicChapter[chapters.size()];
        positions.defaultReturnValue(-1);
        for (int i = 0; i < chapters.size(); i++) {
            ResourceLocation id = chapters.get(i).id();
            Part part = parts.get(id);
            if (part == null) {
                throw new IllegalStateException("Chapter " + id + " is in the manifest without a public part");
            }
            positions.put(id, i);
            payloads[i] = part.payload();
        }
    }

    // Encodes the public parts of the changed chapters and takes the others from previous. A chapter's public part
    // changes only with its own files or a book file, so the loader's changed chapters cover every one that differs.
    public static BookSync build(
            Book book,
            List<ResourceLocation> order,
            Map<ResourceLocation, Chapter> chapters,
            QuestIndex index,
            Codec<Quest> questCodec,
            RegistryOps<?> ops,
            BookSync previous,
            Set<ResourceLocation> changed) {
        List<ChapterManifest.Entry> entries = new ArrayList<>(order.size());
        List<ChapterManifest.Problem> problems = new ArrayList<>();
        for (QuestIndex.BookProblem problem : index.bookProblems()) {
            problems.add(new ChapterManifest.Problem(problem.id(), null, problem.error()));
        }
        Map<ResourceLocation, Part> parts = new HashMap<>();
        for (ResourceLocation id : order) {
            Part part = previous.parts.get(id);
            if (part == null || changed.contains(id)) {
                List<ChapterManifest.Problem> unencoded = new ArrayList<>();
                // toStableString sorts keys, so the same quests always give the same text and hash.
                String quests = GsonHelper.toStableString(
                        encode(id, index, questCodec, ops.withParent(JsonOps.INSTANCE), unencoded));
                part = part(id, quests, unencoded);
            }
            parts.put(id, part);
            Chapter chapter = chapters.get(id);
            if (chapter == null) {
                throw new IllegalStateException("QuestIndex lists chapter " + id + ", which has no chapter file");
            }
            entries.add(new ChapterManifest.Entry(
                    id, chapter.title(), chapter.icon(), chapter.group(), chapter.order(), part.hash()));
            problems.addAll(part.problems());
            addProblems(id, index, problems);
        }
        List<ChapterManifest.Problem> sent =
                problems.subList(0, Math.min(problems.size(), ChapterManifest.MAX_PROBLEMS));
        return new BookSync(book, List.copyOf(entries), List.copyOf(sent), Map.copyOf(parts));
    }

    // A part the payload can't hold is sent empty, so players see an empty chapter instead of being disconnected.
    private static Part part(ResourceLocation chapter, String quests, List<ChapterManifest.Problem> problems) {
        if (quests.length() <= PublicChapter.MAX_LENGTH) {
            return new Part(new PublicChapter(chapter, quests), PublicChapter.hash(quests), List.copyOf(problems));
        }
        LOGGER.warn(
                "Sending chapter {} empty: its visible and locked quests take {} characters, and a chapter can take {}",
                chapter,
                quests.length(),
                PublicChapter.MAX_LENGTH);
        DecodeError tooLarge =
                new DecodeError("", DecodeError.Reason.CHAPTER_TOO_LARGE, Integer.toString(quests.length()));
        problems.add(new ChapterManifest.Problem(chapter, null, tooLarge));
        return new Part(new PublicChapter(chapter, EMPTY_PART), PublicChapter.hash(EMPTY_PART), List.copyOf(problems));
    }

    // Each quest is encoded on its own, so one that fails is left out and reported instead of failing the load. See
    // docs/FORMAT.md#bad-data.
    private static <T> T encode(
            ResourceLocation chapter,
            QuestIndex index,
            Codec<Quest> questCodec,
            RegistryOps<T> ops,
            List<ChapterManifest.Problem> unencoded) {
        Map<ResourceLocation, Dynamic<?>> quests = new HashMap<>();
        IntList members = index.questsIn(chapter);
        for (int i = 0; i < members.size(); i++) {
            int quest = members.getInt(i);
            Quest found = index.quest(quest);
            if (found.visibility() != Visibility.VISIBLE && found.visibility() != Visibility.LOCKED) {
                continue;
            }
            ResourceLocation id = index.id(quest);
            DataResult<T> encoded = questCodec.encodeStart(ops, found.withoutNotes());
            Optional<DataResult.Error<T>> error = encoded.error();
            if (error.isPresent()) {
                LOGGER.warn(
                        "Leaving quest {} out of chapter {}: it failed to encode: {}",
                        id,
                        chapter,
                        error.get().message());
                unencoded.add(new ChapterManifest.Problem(id, found.position(), DecodeError.of(error.get())));
            } else {
                quests.put(id, new Dynamic<>(ops, encoded.getOrThrow()));
            }
        }
        return PART.encodeStart(ops, quests).getOrThrow();
    }

    private static void addProblems(
            ResourceLocation chapter, QuestIndex index, List<ChapterManifest.Problem> problems) {
        IntList members = index.questsIn(chapter);
        for (int i = 0; i < members.size(); i++) {
            int quest = members.getInt(i);
            for (DecodeError problem : index.problems(quest)) {
                problems.add(new ChapterManifest.Problem(
                        index.id(quest), index.quest(quest).position(), problem));
            }
        }
        for (QuestIndex.Skipped skipped : index.skipped(chapter)) {
            problems.add(new ChapterManifest.Problem(skipped.quest(), skipped.position(), skipped.error()));
        }
    }

    public static void register(Supplier<BookSync> current) {
        Platform.CURRENT.registerClientBound(ChapterManifest.TYPE, ChapterManifest.STREAM_CODEC);
        Platform.CURRENT.registerClientBound(PublicChapter.TYPE, PublicChapter.STREAM_CODEC);
        ServerBoundPayloads.register(ChapterRequest.TYPE, ChapterRequest.STREAM_CODEC, (request, player) -> {
            PublicChapter part = current.get().answer(player.getUUID(), request.chapter());
            if (part != null) {
                Platform.CURRENT.send(player, part);
            }
        });
    }

    public ChapterManifest manifest(boolean operator) {
        return operator ? operatorManifest : manifest;
    }

    public void sendManifest(ServerPlayer player) {
        Platform.CURRENT.send(player, manifestFor(player.getUUID(), player.hasPermissions(Commands.LEVEL_GAMEMASTERS)));
    }

    // The manifest to send the player, who may then ask for each chapter once.
    ChapterManifest manifestFor(UUID player, boolean operator) {
        sent.put(player, new boolean[payloads.length]);
        return manifest(operator);
    }

    public void sendManifests(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendManifest(player);
        }
    }

    public void loggedOut(UUID player) {
        sent.remove(player);
    }

    // The part to send for a player's request. Null for a chapter the book doesn't have, such as one a reload removed
    // after the client asked, for a player who hasn't been sent this manifest, and for a chapter the player was already
    // sent since their last manifest. Every team sees every chapter until chapter unlock conditions arrive.
    // TODO(#227): refuse a chapter whose unlock condition the player's team hasn't met.
    @HotPath
    @Nullable
    PublicChapter answer(UUID player, ResourceLocation chapter) {
        int position = positions.getInt(chapter);
        boolean[] answered = sent.get(player);
        if (position < 0 || answered == null || answered[position]) {
            return null;
        }
        answered[position] = true;
        return payloads[position];
    }

    @Nullable
    PublicChapter part(ResourceLocation chapter) {
        Part part = parts.get(chapter);
        return part == null ? null : part.payload();
    }

    private record Part(PublicChapter payload, long hash, List<ChapterManifest.Problem> problems) {}
}
