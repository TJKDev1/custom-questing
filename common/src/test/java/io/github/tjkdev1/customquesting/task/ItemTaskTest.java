package io.github.tjkdev1.customquesting.task;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.datafixers.util.Either;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.pack.QuestLoader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Objects;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ItemTaskTest {
    private static final String TOOLS = "canonical/data/examplepack/customquesting/quest/getting_started/tools.json";

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // The fixture's item task lists "inventory" and examplepack:backpack in from.
    @Test
    void savingTheCanonicalQuestGivesBackItsBytes(@TempDir Path config) throws IOException {
        String quest;
        try (InputStream in =
                Objects.requireNonNull(ItemTaskTest.class.getClassLoader().getResourceAsStream(TOOLS))) {
            quest = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        QuestLoader loader = new QuestLoader(config, CustomQuesting.taskTypes(), CustomQuesting.rewardTypes());

        assertEquals(
                Either.left(quest),
                loader.canonical(
                        ResourceLocation.fromNamespaceAndPath(
                                "examplepack", "customquesting/quest/getting_started/tools.json"),
                        quest,
                        HolderLookup.Provider.create(Stream.empty())));
    }
}
