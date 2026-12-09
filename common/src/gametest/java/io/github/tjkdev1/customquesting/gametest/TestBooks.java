package io.github.tjkdev1.customquesting.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Book;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

public final class TestBooks {
    private TestBooks() {}

    public static <A> A decode(Codec<A> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    public static Map<ResourceLocation, Book> books() {
        return Map.of(
                ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest_book"),
                decode(Book.CODEC, "{\"format\": 1}"));
    }
}
