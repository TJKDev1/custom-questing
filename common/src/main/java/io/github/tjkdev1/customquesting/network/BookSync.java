package io.github.tjkdev1.customquesting.network;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.Visibility;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;

// What players get of the loaded book: the manifest, and each chapter's public part, encoded and hashed once per load
// instead of per player. See docs/DESIGN.md#sync.
public final class BookSync {
    public static final BookSync EMPTY = new BookSync(Book.DEFAULT, List.of(), List.of(), Map.of());

    private final ChapterManifest manifest;
    private final ChapterManifest operatorManifest;
    private final Map<ResourceLocation, Part> parts;

    private BookSync(
            Book book,
            List<ChapterManifest.Entry> chapters,
            List<ChapterManifest.Problem> problems,
            Map<ResourceLocation, Part> parts) {
        this.manifest = new ChapterManifest(book, chapters, List.of());
        this.operatorManifest = new ChapterManifest(book, chapters, problems);
        this.parts = parts;
    }

    // Encodes the public parts of the changed chapters and takes the others from previous. A chapter's public part
    // changes only with its own files or a book file, so the loader's changed chapters cover every one that differs.
    public static BookSync build(
            Book book,
            List<ResourceLocation> order,
            Map<ResourceLocation, Chapter> chapters,
            QuestIndex index,
            Codec<Quest> questCodec,
            BookSync previous,
            Set<ResourceLocation> changed) {
        Codec<Map<ResourceLocation, Quest>> partCodec = Codec.unboundedMap(ResourceLocation.CODEC, questCodec);
        List<ChapterManifest.Entry> entries = new ArrayList<>(order.size());
        List<ChapterManifest.Problem> problems = new ArrayList<>();
        Map<ResourceLocation, Part> parts = new HashMap<>();
        for (ResourceLocation id : order) {
            Part part = previous.parts.get(id);
            if (part == null || changed.contains(id)) {
                String quests = encode(id, index, partCodec);
                part = new Part(new PublicChapter(id, quests), PublicChapter.hash(quests));
            }
            parts.put(id, part);
            Chapter chapter = chapters.get(id);
            if (chapter == null) {
                throw new IllegalStateException("QuestIndex lists chapter " + id + ", which has no chapter file");
            }
            entries.add(new ChapterManifest.Entry(
                    id, chapter.title(), chapter.icon(), chapter.group(), chapter.order(), part.hash()));
            addProblems(id, index, problems);
        }
        return new BookSync(book, List.copyOf(entries), List.copyOf(problems), Map.copyOf(parts));
    }

    // toStableString sorts keys, so the same quests always give the same text and hash.
    private static String encode(
            ResourceLocation chapter, QuestIndex index, Codec<Map<ResourceLocation, Quest>> partCodec) {
        Map<ResourceLocation, Quest> quests = new HashMap<>();
        IntList members = index.questsIn(chapter);
        for (int i = 0; i < members.size(); i++) {
            int quest = members.getInt(i);
            Quest found = index.quest(quest);
            if (found.visibility() == Visibility.VISIBLE || found.visibility() == Visibility.LOCKED) {
                quests.put(index.id(quest), found.withoutNotes());
            }
        }
        return GsonHelper.toStableString(
                partCodec.encodeStart(JsonOps.INSTANCE, quests).getOrThrow());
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
        ServerBoundPayloads.register(
                ChapterRequest.TYPE,
                ChapterRequest.STREAM_CODEC,
                (request, player) ->
                        current.get().answer(request).ifPresent(part -> Platform.CURRENT.send(player, part)));
    }

    public ChapterManifest manifest(boolean operator) {
        return operator ? operatorManifest : manifest;
    }

    public void sendManifest(ServerPlayer player) {
        Platform.CURRENT.send(player, manifest(player.hasPermissions(Commands.LEVEL_GAMEMASTERS)));
    }

    public void sendManifests(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendManifest(player);
        }
    }

    // Empty for a chapter the book doesn't have, such as one a reload removed after the client asked. Every team
    // sees every chapter until chapter unlock conditions arrive.
    // TODO(#227): refuse a chapter whose unlock condition the player's team hasn't met.
    public Optional<PublicChapter> answer(ChapterRequest request) {
        return Optional.ofNullable(parts.get(request.chapter())).map(Part::payload);
    }

    private record Part(PublicChapter payload, long hash) {}
}
