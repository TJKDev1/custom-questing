package io.github.tjkdev1.customquesting.network;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestText;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jspecify.annotations.Nullable;

// Sent on join and after every reload: the book's settings and its chapters in order, each with the hash of its public
// part. problems is empty for players below permission level 2. See docs/DESIGN.md#sync.
public record ChapterManifest(Book book, List<Entry> chapters, List<Problem> problems) implements CustomPacketPayload {
    // A large book can have thousands of problems, and a dependency cycle names every quest in it. Cut to these limits,
    // the operator manifest stays under 1 MiB. The server log lists every problem in full.
    public static final int MAX_PROBLEMS = 500;
    static final int MAX_TEXT = 256;

    public static final Type<ChapterManifest> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "chapter_manifest"));

    public static final StreamCodec<FriendlyByteBuf, ChapterManifest> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.fromCodec(Book.CODEC),
            ChapterManifest::book,
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list()),
            ChapterManifest::chapters,
            Problem.STREAM_CODEC.apply(ByteBufCodecs.list()),
            ChapterManifest::problems,
            ChapterManifest::new);

    @Override
    public Type<ChapterManifest> type() {
        return TYPE;
    }

    public record Entry(
            ResourceLocation id,
            QuestText title,
            @Nullable ResourceLocation icon,
            @Nullable String group,
            int order,
            long hash) {
        // A random 64-bit hash takes 8 bytes as a long and up to 10 as a VarLong.
        private static final StreamCodec<FriendlyByteBuf, Long> HASH =
                StreamCodec.of(FriendlyByteBuf::writeLong, FriendlyByteBuf::readLong);

        static final StreamCodec<FriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC,
                Entry::id,
                ByteBufCodecs.fromCodec(QuestText.CODEC),
                Entry::title,
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC),
                entry -> Optional.ofNullable(entry.icon),
                ByteBufCodecs.optional(ByteBufCodecs.STRING_UTF8),
                entry -> Optional.ofNullable(entry.group),
                ByteBufCodecs.VAR_INT,
                Entry::order,
                HASH,
                Entry::hash,
                (id, title, icon, group, order, hash) ->
                        new Entry(id, title, icon.orElse(null), group.orElse(null), order, hash));
    }

    // An error or warning the loader reported for a quest in one of the chapters, or for a whole chapter or book, whose
    // id is then in quest. position is null if decoding stopped before it.
    public record Problem(ResourceLocation quest, Quest.@Nullable Position position, DecodeError error) {
        private static final StreamCodec<FriendlyByteBuf, Quest.Position> POSITION = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Quest.Position::x, ByteBufCodecs.DOUBLE, Quest.Position::y, Quest.Position::new);

        private static final StreamCodec<FriendlyByteBuf, String> TEXT =
                ByteBufCodecs.stringUtf8(MAX_TEXT).<FriendlyByteBuf>cast().map(text -> text, Problem::cut);

        private static final StreamCodec<FriendlyByteBuf, DecodeError> ERROR = StreamCodec.composite(
                TEXT,
                DecodeError::path,
                ByteBufCodecs.STRING_UTF8.map(DecodeError.Reason::valueOf, DecodeError.Reason::name),
                DecodeError::reason,
                TEXT,
                DecodeError::value,
                DecodeError::new);

        static final StreamCodec<FriendlyByteBuf, Problem> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC,
                Problem::quest,
                ByteBufCodecs.optional(POSITION),
                problem -> Optional.ofNullable(problem.position),
                ERROR,
                Problem::error,
                (quest, position, error) -> new Problem(quest, position.orElse(null), error));

        // Ends with an ellipsis when cut, and never splits a surrogate pair.
        private static String cut(String text) {
            if (text.length() <= MAX_TEXT) {
                return text;
            }
            int end = MAX_TEXT - 1;
            if (Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            return text.substring(0, end) + "\u2026";
        }
    }
}
