package io.github.tjkdev1.customquesting.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ItemFilterTest {
    private static final TagKey<Item> ORES =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("customquesting_test", "ores"));

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    // ItemPredicate reads item lists and tags through the registry lookup in the ops, as the loader's ops will.
    private static final DynamicOps<JsonElement> OPS = RegistryOps.create(
            JsonOps.INSTANCE, HolderLookup.Provider.create(Stream.of(BuiltInRegistries.ITEM.asLookup())));

    @BeforeAll
    static void bindTags() {
        BuiltInRegistries.ITEM.bindTags(Map.of(ORES, List.<Holder<Item>>of(Items.IRON_ORE.builtInRegistryHolder())));
    }

    @AfterAll
    static void unbindTags() {
        BuiltInRegistries.ITEM.resetTags();
    }

    @Test
    void idMatchesOnlyThatItem() {
        ItemFilter filter = parse("{\"id\":\"minecraft:diamond\"}");

        assertTrue(filter.test(new ItemStack(Items.DIAMOND)));
        assertFalse(filter.test(new ItemStack(Items.EMERALD)));
    }

    @Test
    void tagMatchesOnlyItemsInTheTag() {
        ItemFilter filter = parse("{\"tag\":\"customquesting_test:ores\"}");

        assertTrue(filter.test(new ItemStack(Items.IRON_ORE)));
        assertFalse(filter.test(new ItemStack(Items.GOLD_ORE)));
    }

    @Test
    void componentsMatchOnlyStacksWithThoseValues() {
        ItemFilter filter = parse("{\"id\":\"minecraft:iron_sword\",\"components\":{\"minecraft:damage\":5}}");
        ItemStack damaged = new ItemStack(Items.IRON_SWORD);
        damaged.set(DataComponents.DAMAGE, 5);

        assertTrue(filter.test(damaged));
        assertFalse(filter.test(new ItemStack(Items.IRON_SWORD)));
    }

    @Test
    void componentsDoNotWidenTheId() {
        ItemFilter filter = parse("{\"id\":\"minecraft:iron_sword\",\"components\":{\"minecraft:damage\":5}}");
        ItemStack otherItem = new ItemStack(Items.GOLDEN_SWORD);
        otherItem.set(DataComponents.DAMAGE, 5);

        assertFalse(filter.test(otherItem));
    }

    @Test
    void predicateAloneIsEnough() {
        ItemFilter filter = parse("{\"predicate\":{\"items\":\"minecraft:diamond\",\"count\":{\"min\":2}}}");

        assertTrue(filter.test(new ItemStack(Items.DIAMOND, 2)));
        assertFalse(filter.test(new ItemStack(Items.DIAMOND, 1)));
        assertFalse(filter.test(new ItemStack(Items.EMERALD, 2)));
    }

    @Test
    void predicateNarrowsATag() {
        ItemFilter filter = parse("{\"tag\":\"customquesting_test:ores\",\"predicate\":{\"count\":{\"min\":2}}}");

        assertTrue(filter.test(new ItemStack(Items.IRON_ORE, 2)));
        assertFalse(filter.test(new ItemStack(Items.IRON_ORE, 1)));
        assertFalse(filter.test(new ItemStack(Items.GOLD_ORE, 2)));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"items\":\"minecraft:oak_planks\"}",
                "{\"count\":{\"min\":2}}",
                "{\"components\":{\"minecraft:damage\":5}}",
                "{\"predicates\":{\"minecraft:damage\":{\"damage\":5}}}"
            })
    void predicateMatchesAsVanillasItemPredicateDoes(String predicateJson) {
        ItemPredicate vanilla = ItemPredicate.CODEC
                .parse(OPS, JsonParser.parseString(predicateJson))
                .getOrThrow();
        ItemFilter filter = parse("{\"predicate\":" + predicateJson + "}");
        ItemStack damagedSword = new ItemStack(Items.IRON_SWORD);
        damagedSword.set(DataComponents.DAMAGE, 5);

        for (ItemStack stack : List.of(
                new ItemStack(Items.OAK_PLANKS, 1),
                new ItemStack(Items.OAK_PLANKS, 2),
                damagedSword,
                new ItemStack(Items.IRON_SWORD))) {
            assertEquals(vanilla.test(stack), filter.test(stack), predicateJson + " on " + stack);
        }
    }

    @Test
    void predicateKeepsItsSubPredicates() {
        ItemFilter filter = parse("{\"predicate\":{\"predicates\":{\"minecraft:damage\":{\"damage\":5}}}}");
        ItemStack damaged = new ItemStack(Items.IRON_SWORD);
        damaged.set(DataComponents.DAMAGE, 5);

        assertTrue(filter.test(damaged));
        assertFalse(filter.test(new ItemStack(Items.IRON_SWORD)));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"id\":\"minecraft:diamond\"}",
                "{\"tag\":\"customquesting_test:ores\"}",
                "{\"id\":\"minecraft:iron_sword\",\"components\":{\"minecraft:damage\":5}}",
                "{\"predicate\":{\"items\":\"minecraft:diamond\",\"count\":{\"min\":2}}}",
                "{\"tag\":\"customquesting_test:ores\",\"predicate\":{\"items\":\"#customquesting_test:ores\"}}"
            })
    void encodingADecodedFilterGivesBackTheSameJson(String json) {
        assertEquals(
                json,
                ItemFilter.CODEC.encodeStart(OPS, parse(json)).getOrThrow().toString());
    }

    @Test
    void idAndTagTogetherAreRejected() {
        assertEquals(
                "id: set either id or tag, not both",
                error("{\"id\":\"minecraft:diamond\",\"tag\":\"customquesting_test:ores\"}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"components\":{\"minecraft:damage\":5}}"})
    void filterWithoutIdTagOrPredicateIsRejected(String json) {
        assertEquals("id: missing; set id, tag or predicate", error(json));
    }

    @Test
    void unknownItemIsRejectedNamingTheField() {
        assertTrue(error("{\"id\":\"minecraft:no_such_item\"}").startsWith("id: Unknown registry key"));
    }

    @Test
    void airIsRejectedNamingTheField() {
        assertEquals("id: Item must not be minecraft:air", error("{\"id\":\"minecraft:air\"}"));
    }

    @Test
    void malformedTagIsRejectedNamingTheField() {
        assertTrue(error("{\"tag\":\"Not An Id\"}").startsWith("tag: Not a valid resource location"));
    }

    @Test
    void unknownComponentIsRejectedNamingTheField() {
        assertTrue(error("{\"id\":\"minecraft:diamond\",\"components\":{\"minecraft:no_such_component\":1}}")
                .startsWith("components: "));
    }

    @Test
    void invalidPredicateIsRejectedNamingTheField() {
        assertTrue(error("{\"predicate\":{\"count\":\"many\"}}").startsWith("predicate: "));
    }

    private static ItemFilter parse(String json) {
        return ItemFilter.CODEC.parse(OPS, JsonParser.parseString(json)).getOrThrow();
    }

    private static String error(String json) {
        DataResult<ItemFilter> result = ItemFilter.CODEC.parse(OPS, JsonParser.parseString(json));
        return result.error().orElseThrow().message();
    }
}
