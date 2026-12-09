package io.github.tjkdev1.customquesting.quest;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

// Builds a QuestIndex from JSON strings, starting with the book examplepack:main. Each test passes the quest codec,
// because tests register different task and reward types.
public final class TestBook {
    private final Codec<Quest> questCodec;
    private final Map<ResourceLocation, Book> books = new HashMap<>();
    private final Map<ResourceLocation, Chapter> chapters = new HashMap<>();
    private final Map<ResourceLocation, Quest> quests = new HashMap<>();
    private final List<QuestIndex.Skipped> skipped = new ArrayList<>();

    public TestBook(Codec<Quest> questCodec) {
        this.questCodec = questCodec;
        book("main", "");
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("examplepack", path);
    }

    public static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    // fields are written into the object after its format, or after a chapter's or quest's title, which is its path.
    public void book(String path, String fields) {
        books.put(id(path), decode(Book.CODEC, "{\"format\": 1" + fields + "}"));
    }

    public void removeBooks() {
        books.clear();
    }

    public void chapter(String path, String fields) {
        chapters.put(id(path), decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"" + path + "\"" + fields + "}"));
    }

    public Quest quest(String path, String fields) {
        Quest quest = decode(questCodec, "{\"title\": \"" + path + "\"" + fields + "}");
        quests.put(id(path), quest);
        return quest;
    }

    public void removeQuests() {
        quests.clear();
    }

    public void skip(QuestIndex.Skipped quest) {
        skipped.add(quest);
    }

    public QuestIndex build() {
        return new QuestIndex(books, chapters, quests, skipped);
    }
}
