package io.github.tjkdev1.customquesting.gametest;

import io.github.tjkdev1.customquesting.editor.RegistryExport;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.jspecify.annotations.Nullable;

// Each loader registers these through a @GameTestGenerator method and passes the id of its own empty structure. The
// expected ids are vanilla 1.21.1's, from CriteriaTriggers and BuiltinStructures.
public final class EditorDataGameTests {
    private static final String BATCH = "customquesting";
    private static final List<String> TRIGGERS = List.of(
            "allay_drop_item_on_block",
            "any_block_use",
            "avoid_vibration",
            "bee_nest_destroyed",
            "bred_animals",
            "brewed_potion",
            "changed_dimension",
            "channeled_lightning",
            "construct_beacon",
            "consume_item",
            "crafter_recipe_crafted",
            "cured_zombie_villager",
            "default_block_use",
            "effects_changed",
            "enchanted_item",
            "enter_block",
            "entity_hurt_player",
            "entity_killed_player",
            "fall_after_explosion",
            "fall_from_height",
            "filled_bucket",
            "fishing_rod_hooked",
            "hero_of_the_village",
            "impossible",
            "inventory_changed",
            "item_durability_changed",
            "item_used_on_block",
            "kill_mob_near_sculk_catalyst",
            "killed_by_crossbow",
            "levitation",
            "lightning_strike",
            "location",
            "nether_travel",
            "placed_block",
            "player_generates_container_loot",
            "player_hurt_entity",
            "player_interacted_with_entity",
            "player_killed_entity",
            "recipe_crafted",
            "recipe_unlocked",
            "ride_entity_in_lava",
            "shot_crossbow",
            "slept_in_bed",
            "slide_down_block",
            "started_riding",
            "summoned_entity",
            "tame_animal",
            "target_hit",
            "thrown_item_picked_up_by_entity",
            "thrown_item_picked_up_by_player",
            "tick",
            "used_ender_eye",
            "used_totem",
            "using_item",
            "villager_trade",
            "voluntary_exile");
    private static final List<String> STRUCTURES = List.of(
            "ancient_city",
            "bastion_remnant",
            "buried_treasure",
            "desert_pyramid",
            "end_city",
            "fortress",
            "igloo",
            "jungle_pyramid",
            "mansion",
            "mineshaft",
            "mineshaft_mesa",
            "monument",
            "nether_fossil",
            "ocean_ruin_cold",
            "ocean_ruin_warm",
            "pillager_outpost",
            "ruined_portal",
            "ruined_portal_desert",
            "ruined_portal_jungle",
            "ruined_portal_mountain",
            "ruined_portal_nether",
            "ruined_portal_ocean",
            "ruined_portal_swamp",
            "shipwreck",
            "shipwreck_beached",
            "stronghold",
            "swamp_hut",
            "trail_ruins",
            "trial_chambers",
            "village_desert",
            "village_plains",
            "village_savanna",
            "village_snowy",
            "village_taiga");

    private EditorDataGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(new TestFunction(
                BATCH,
                "editordata.exportsvanillaregistries",
                emptyStructure,
                100,
                0L,
                true,
                EditorDataGameTests::exportsVanillaRegistries));
    }

    private static void exportsVanillaRegistries(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        RegistryExport export = RegistryExport.of(
                server.registryAccess(), server.getAdvancements().getAllAdvancements());

        helper.assertValueEqual(vanillaIds(export, "trigger_type"), TRIGGERS, "the exported vanilla triggers");
        helper.assertValueEqual(
                vanillaIds(export, "worldgen/structure"), STRUCTURES, "the exported vanilla structures");
        helper.assertValueEqual(
                vanillaIds(export, "dimension"),
                List.of("overworld", "the_end", "the_nether"),
                "the exported vanilla dimensions");
        assertName(helper, export, "item", "stone", "Stone");
        assertName(helper, export, "block", "oak_log", "Oak Log");
        assertName(helper, export, "entity_type", "zombie", "Zombie");
        assertName(helper, export, "mob_effect", "speed", "Speed");
        assertName(helper, export, "enchantment", "sharpness", "Sharpness");
        assertName(helper, export, "worldgen/biome", "plains", "Plains");
        assertName(helper, export, "worldgen/structure", "igloo", null);
        helper.assertTrue(
                registry(export, "item").tags().stream()
                        .anyMatch(tag -> tag.id().equals(ResourceLocation.withDefaultNamespace("logs"))
                                && tag.entries().contains(ResourceLocation.withDefaultNamespace("oak_log"))),
                "Expected the item tag minecraft:logs to hold minecraft:oak_log");
        helper.assertTrue(
                export.advancements()
                        .contains(new RegistryExport.AdvancementEntry(
                                ResourceLocation.withDefaultNamespace("story/root"), "Minecraft")),
                "Expected the advancement minecraft:story/root titled Minecraft");
        helper.succeed();
    }

    private static RegistryExport.RegistryList registry(RegistryExport export, String path) {
        ResourceLocation id = ResourceLocation.withDefaultNamespace(path);
        return export.registries().stream()
                .filter(registry -> registry.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("The export has no registry " + id));
    }

    private static List<String> vanillaIds(RegistryExport export, String registry) {
        Predicate<ResourceLocation> vanilla = id -> id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE);
        return registry(export, registry).entries().stream()
                .map(RegistryExport.Entry::id)
                .filter(vanilla)
                .map(ResourceLocation::getPath)
                .toList();
    }

    private static void assertName(
            GameTestHelper helper, RegistryExport export, String registry, String path, @Nullable String name) {
        ResourceLocation id = ResourceLocation.withDefaultNamespace(path);
        helper.assertTrue(
                registry(export, registry).entries().contains(new RegistryExport.Entry(id, name)),
                "Expected " + id + " in minecraft:" + registry + " named " + name);
    }
}
