package io.github.tjkdev1.customquesting.gametest;

import static io.github.tjkdev1.customquesting.gametest.TestTasks.assertProgress;
import static io.github.tjkdev1.customquesting.gametest.TestTasks.criterion;
import static io.github.tjkdev1.customquesting.gametest.TestTasks.start;

import io.github.tjkdev1.customquesting.task.CraftTask;
import io.github.tjkdev1.customquesting.task.CriterionTask;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

// One test per trigger or hook that a generic task in docs/FORMAT.md#generic-tasks is built on. Each performs the
// action through the code the game runs for it, from the packet handler where there is one, and never calls the
// trigger.
public final class GenericTaskGameTests {
    private static final String BATCH = "customquesting";
    private static final String FISHING_BATCH = "customquesting_fishing";
    private static final BlockPos TARGET = new BlockPos(2, 0, 0);

    private GenericTaskGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(
                // Shift-click crafting runs one craft per result stack, and recipe_crafted fires once per craft.
                // Two logs make eight planks in two crafts.
                test(emptyStructure, "recipecraftedfiresoncepercraft", (helper, player) -> {
                    CriterionTask crafted = start(player, "crafted", criterion(player, """
                            {"trigger": "minecraft:recipe_crafted", "conditions": {"recipe_id": "minecraft:oak_planks"}}
                            """), 100);
                    CriterionTask arrived = start(player, "arrived", criterion(player, """
                            {"trigger": "minecraft:inventory_changed",
                             "conditions": {"items": [{"items": "minecraft:oak_planks"}]}}
                            """), 100);
                    InventoryMenu menu = player.inventoryMenu;
                    menu.getSlot(InventoryMenu.CRAFT_SLOT_START).set(new ItemStack(Items.OAK_LOG, 2));
                    menu.clicked(InventoryMenu.RESULT_SLOT, 0, ClickType.QUICK_MOVE, player);
                    helper.assertValueEqual(player.getInventory().countItem(Items.OAK_PLANKS), 8, "planks crafted");
                    assertProgress(player, crafted, 2);
                    succeedWhenProgress(helper, player, arrived, 1);
                }),
                test(emptyStructure, "playerkilledentityfiresonkill", (helper, player) -> {
                    CriterionTask task = start(player, "kill", criterion(player, """
                            {"trigger": "minecraft:player_killed_entity",
                             "conditions": {"entity": {"type": "minecraft:chicken"}}}
                            """), 1);
                    Entity chicken = helper.spawnWithNoFreeWill(EntityType.CHICKEN, TARGET);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_SWORD));
                    // A full-strength hit needs the attack cooldown to have recharged.
                    helper.runAfterDelay(
                            20,
                            () -> player.connection.handleInteract(
                                    ServerboundInteractPacket.createAttackPacket(chicken, false)));
                    succeedWhenProgress(helper, player, task, 1);
                }),
                // Placing planks against stone also counts as using the planks on the stone.
                test(emptyStructure, "placingablockalsofiresblockuseontheblockbehind", (helper, player) -> {
                    CriterionTask placed = start(player, "place", criterion(player, """
                            {"trigger": "minecraft:placed_block",
                             "conditions": {"location": [{"condition": "minecraft:location_check",
                                                          "predicate": {"block": {"blocks": "minecraft:oak_planks"}}}]}}
                            """), 5);
                    CriterionTask usedOnStone = start(player, "item_use_on_stone", criterion(player, """
                            {"trigger": "minecraft:item_used_on_block",
                             "conditions": {"location": [{"condition": "minecraft:location_check",
                                                          "predicate": {"block": {"blocks": "minecraft:stone"}}}]}}
                            """), 5);
                    CriterionTask anyUseOnStone = start(player, "any_use_on_stone", criterion(player, """
                            {"trigger": "minecraft:any_block_use",
                             "conditions": {"location": [{"condition": "minecraft:location_check",
                                                          "predicate": {"block": {"blocks": "minecraft:stone"}}}]}}
                            """), 5);
                    helper.setBlock(TARGET, Blocks.STONE);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_PLANKS));
                    useOn(helper, player, TARGET);
                    helper.assertBlockPresent(Blocks.OAK_PLANKS, TARGET.above());
                    assertProgress(player, placed, 1);
                    assertProgress(player, usedOnStone, 1);
                    assertProgress(player, anyUseOnStone, 1);
                    succeed(helper, player);
                }),
                // default_block_use fires only when the block reacts to the click without using the held item.
                // When the composter takes the seeds, item_used_on_block fires instead. any_block_use fires for both.
                test(emptyStructure, "blockusetriggersdependonwhatreacts", (helper, player) -> {
                    CriterionTask byBlock = start(player, "default_use", criterion(player, """
                            {"trigger": "minecraft:default_block_use"}
                            """), 5);
                    CriterionTask byItem = start(player, "item_use", criterion(player, """
                            {"trigger": "minecraft:item_used_on_block"}
                            """), 5);
                    CriterionTask any = start(player, "any_use", criterion(player, """
                            {"trigger": "minecraft:any_block_use"}
                            """), 5);
                    helper.setBlock(TARGET, Blocks.NOTE_BLOCK);
                    useOn(helper, player, TARGET);
                    helper.setBlock(TARGET, Blocks.COMPOSTER);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT_SEEDS));
                    useOn(helper, player, TARGET);
                    assertProgress(player, byBlock, 1);
                    assertProgress(player, byItem, 1);
                    assertProgress(player, any, 2);
                    succeed(helper, player);
                }),
                test(emptyStructure, "consumeitemfiresoneating", (helper, player) -> {
                    CriterionTask task = start(player, "eat", criterion(player, """
                            {"trigger": "minecraft:consume_item", "conditions": {"item": {"items": "minecraft:bread"}}}
                            """), 1);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
                    useItem(player);
                    succeedWhenProgress(helper, player, task, 1);
                }),
                // player_interacted_with_entity fires only if the click does something. An empty hand does
                // nothing to a cow; wheat feeds it.
                test(emptyStructure, "interactfiresonlywhentheclickdoessomething", (helper, player) -> {
                    CriterionTask task = start(player, "interact", criterion(player, """
                            {"trigger": "minecraft:player_interacted_with_entity",
                             "conditions": {"entity": {"type": "minecraft:cow"}}}
                            """), 5);
                    Entity cow = helper.spawnWithNoFreeWill(EntityType.COW, TARGET);
                    interact(player, cow);
                    assertProgress(player, task, 0);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT));
                    interact(player, cow);
                    assertProgress(player, task, 1);
                    succeed(helper, player);
                }),
                // location fires every 20 ticks while the player is online, so a count on it counts seconds.
                test(emptyStructure, "locationfireseverysecond", (helper, player) -> {
                    CriterionTask task = start(player, "location", criterion(player, """
                            {"trigger": "minecraft:location",
                             "conditions": {"player": {"location": {"dimension": "minecraft:overworld"}}}}
                            """), 5);
                    succeedWhenProgress(helper, player, task, 2);
                }),
                test(emptyStructure, "changeddimensionfiresontravel", (helper, player) -> {
                    CriterionTask task = start(player, "travel", criterion(player, """
                            {"trigger": "minecraft:changed_dimension", "conditions": {"to": "minecraft:the_nether"}}
                            """), 1);
                    player.changeDimension(new DimensionTransition(
                            player.server.getLevel(Level.NETHER),
                            player.position(),
                            Vec3.ZERO,
                            0,
                            0,
                            DimensionTransition.DO_NOTHING));
                    assertProgress(player, task, 1);
                    succeed(helper, player);
                }),
                test(emptyStructure, "tameanimalfireswhentamingsucceeds", (helper, player) -> {
                    CriterionTask task = start(player, "tame", criterion(player, """
                            {"trigger": "minecraft:tame_animal", "conditions": {"entity": {"type": "minecraft:wolf"}}}
                            """), 5);
                    Wolf wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, TARGET);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BONE));
                    // Each bone tames with a chance of 1 in 3, so 40 bones fail to tame with a chance of 1 in 10^7.
                    for (int i = 0; i < 40 && !wolf.isTame(); i++) {
                        interact(player, wolf);
                    }
                    assertProgress(player, task, 1);
                    succeed(helper, player);
                }),
                // Bred parents need their AI: BreedGoal finds the partner and spawns the calf.
                test(emptyStructure, "bredanimalsfiresforthefeedingplayer", (helper, player) -> {
                    CriterionTask task = start(player, "breed", criterion(player, """
                            {"trigger": "minecraft:bred_animals", "conditions": {"child": {"type": "minecraft:cow"}}}
                            """), 1);
                    Cow first = helper.spawn(EntityType.COW, TARGET);
                    Cow second = helper.spawn(EntityType.COW, TARGET.south());
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WHEAT));
                    interact(player, first);
                    interact(player, second);
                    succeedWhenProgress(helper, player, task, 1);
                }),
                // The hook starts on the water, because GameTest's barriers around the structure stop a cast from eye
                // height. 300 ticks of lure is what Lure III gives, which brings a bite within 380 ticks. The test
                // reels in when the bite's splash sound arrives, as a player does. The pool reaches past the structure,
                // so the test runs alone.
                test(emptyStructure, FISHING_BATCH, 600, "fishingrodhookedfiresonacatch", (helper, player) -> {
                    CriterionTask task = start(player, "fish", criterion(player, """
                            {"trigger": "minecraft:fishing_rod_hooked",
                             "conditions": {"rod": {"items": "minecraft:fishing_rod"}}}
                            """), 1);
                    for (int x = 2; x <= 5; x++) {
                        for (int z = -1; z <= 2; z++) {
                            helper.setBlock(new BlockPos(x, -1, z), Blocks.WATER);
                        }
                    }
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));
                    FishingHook hook = new FishingHook(player, helper.getLevel(), 0, 300);
                    Vec3 water = helper.absoluteVec(new Vec3(3.5, 0, 0.5));
                    hook.moveTo(water.x, water.y, water.z, 0, 0);
                    hook.setDeltaMovement(Vec3.ZERO);
                    helper.getLevel().addFreshEntity(hook);
                    helper.onEachTick(() -> {
                        for (Object packet : TestPlayers.received(player)) {
                            if (packet instanceof ClientboundSoundPacket sound
                                    && sound.getSound().is(SoundEvents.FISHING_BOBBER_SPLASH.getLocation())) {
                                useItem(player);
                            }
                        }
                    });
                    succeedWhenProgress(helper, player, task, 1);
                }),
                test(emptyStructure, "enchanteditemfiresonenchantingtable", (helper, player) -> {
                    CriterionTask task = start(player, "enchant", criterion(player, """
                            {"trigger": "minecraft:enchanted_item",
                             "conditions": {"item": {"items": "minecraft:iron_sword"}}}
                            """), 5);
                    helper.setBlock(TARGET, Blocks.ENCHANTING_TABLE);
                    useOn(helper, player, TARGET);
                    AbstractContainerMenu menu = player.containerMenu;
                    menu.getSlot(0).set(new ItemStack(Items.IRON_SWORD));
                    menu.getSlot(1).set(new ItemStack(Items.LAPIS_LAZULI, 3));
                    player.connection.handleContainerButtonClick(
                            new ServerboundContainerButtonClickPacket(menu.containerId, 0));
                    assertProgress(player, task, 1);
                    succeed(helper, player);
                }),
                // brewed_potion fires when a potion is taken out of a brewing stand, brewed there or not.
                test(emptyStructure, "brewedpotionfiresonanypotiontaken", (helper, player) -> {
                    CriterionTask task = start(player, "brew", criterion(player, """
                            {"trigger": "minecraft:brewed_potion", "conditions": {"potion": "minecraft:awkward"}}
                            """), 5);
                    helper.setBlock(TARGET, Blocks.BREWING_STAND);
                    useOn(helper, player, TARGET);
                    AbstractContainerMenu menu = player.containerMenu;
                    menu.getSlot(0).set(PotionContents.createItemStack(Items.POTION, Potions.AWKWARD));
                    menu.clicked(0, 0, ClickType.PICKUP, player);
                    assertProgress(player, task, 1);
                    succeed(helper, player);
                }),
                test(emptyStructure, "villagertradefiresontrade", (helper, player) -> {
                    CriterionTask task = start(player, "trade", criterion(player, """
                            {"trigger": "minecraft:villager_trade", "conditions": {"item": {"items": "minecraft:bread"}}}
                            """), 5);
                    Villager villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, TARGET);
                    villager.getOffers()
                            .add(new MerchantOffer(
                                    new ItemCost(Items.EMERALD), new ItemStack(Items.BREAD), 10, 1, 0.05F));
                    interact(player, villager);
                    AbstractContainerMenu menu = player.containerMenu;
                    menu.getSlot(0).set(new ItemStack(Items.EMERALD));
                    menu.clicked(2, 0, ClickType.PICKUP, player);
                    assertProgress(player, task, 1);
                    succeed(helper, player);
                }),
                test(emptyStructure, "craftcountsthecraftingtableresulttaken", (helper, player) -> {
                    CraftTask task = start(player, "craft_table", Items.OAK_PLANKS, 100);
                    AbstractContainerMenu menu = open(helper, player, Blocks.CRAFTING_TABLE);
                    menu.getSlot(1).set(new ItemStack(Items.OAK_LOG, 2));
                    menu.clicked(0, 0, ClickType.PICKUP, player);
                    helper.assertValueEqual(menu.getCarried().getCount(), 4, "planks taken");
                    assertProgress(player, task, 4);
                    succeed(helper, player);
                }),
                // Shift-clicking repeats the craft while the grid still makes the same item.
                test(emptyStructure, "craftcountseverycraftofashiftclick", (helper, player) -> {
                    CraftTask task = start(player, "craft_shift", Items.OAK_PLANKS, 100);
                    InventoryMenu menu = player.inventoryMenu;
                    menu.getSlot(InventoryMenu.CRAFT_SLOT_START).set(new ItemStack(Items.OAK_LOG, 2));
                    menu.clicked(InventoryMenu.RESULT_SLOT, 0, ClickType.QUICK_MOVE, player);
                    helper.assertValueEqual(player.getInventory().countItem(Items.OAK_PLANKS), 8, "planks crafted");
                    assertProgress(player, task, 8);
                    succeed(helper, player);
                }),
                // The crafter calls ItemStack.onCraftedBySystem, which has no player to credit.
                test(emptyStructure, "craftignoresthecrafter", (helper, player) -> {
                    CraftTask task = start(player, "craft_crafter", Items.OAK_PLANKS, 100);
                    helper.setBlock(TARGET, Blocks.CRAFTER);
                    CrafterBlockEntity crafter = helper.getBlockEntity(TARGET);
                    crafter.setItem(0, new ItemStack(Items.OAK_LOG));
                    helper.setBlock(TARGET.above(), Blocks.REDSTONE_BLOCK);
                    helper.succeedWhen(() -> {
                        helper.assertTrue(crafter.getItem(0).isEmpty(), "The crafter didn't craft");
                        assertProgress(player, task, 0);
                        TestPlayers.leave(player);
                    });
                }),
                // A shift-click calls ItemStack.onCraftedBy twice on furnace-type result slots, the second time
                // with an amount of 0.
                test(emptyStructure, "craftcountsfurnaceresults", (helper, player) -> {
                    CraftTask task = start(player, "craft_furnace", Items.IRON_INGOT, 100);
                    AbstractContainerMenu menu = open(helper, player, Blocks.FURNACE);
                    menu.getSlot(2).set(new ItemStack(Items.IRON_INGOT, 3));
                    menu.clicked(2, 0, ClickType.PICKUP, player);
                    assertProgress(player, task, 3);
                    menu.getSlot(2).set(new ItemStack(Items.IRON_INGOT, 2));
                    menu.clicked(2, 0, ClickType.QUICK_MOVE, player);
                    assertProgress(player, task, 5);
                    succeed(helper, player);
                }),
                // The number key moves the result to that hotbar slot, which must be empty.
                test(emptyStructure, "craftcountsfurnaceresultstakenwithanumberkey", (helper, player) -> {
                    CraftTask task = start(player, "craft_furnace_swap", Items.IRON_INGOT, 100);
                    List<Block> furnaces = List.of(Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER);
                    for (int hotbar = 0; hotbar < furnaces.size(); hotbar++) {
                        AbstractContainerMenu menu = open(helper, player, furnaces.get(hotbar));
                        menu.getSlot(2).set(new ItemStack(Items.IRON_INGOT, 3));
                        menu.clicked(2, hotbar, ClickType.SWAP, player);
                        helper.assertValueEqual(
                                player.getInventory().getItem(hotbar).getCount(), 3, "ingots moved");
                    }
                    assertProgress(player, task, 9);
                    succeed(helper, player);
                }),
                test(emptyStructure, "craftcountsstonecutterresults", (helper, player) -> {
                    CraftTask task = start(player, "craft_stonecutter", Items.STONE_SLAB, 100);
                    StonecutterMenu menu = (StonecutterMenu) open(helper, player, Blocks.STONECUTTER);
                    menu.getSlot(0).set(new ItemStack(Items.STONE, 3));
                    int slab = 0;
                    while (!menu.getRecipes()
                            .get(slab)
                            .value()
                            .getResultItem(player.registryAccess())
                            .is(Items.STONE_SLAB)) {
                        slab++;
                    }
                    player.connection.handleContainerButtonClick(
                            new ServerboundContainerButtonClickPacket(menu.containerId, slab));
                    menu.clicked(1, 0, ClickType.PICKUP, player);
                    assertProgress(player, task, 2);
                    menu.clicked(1, 0, ClickType.QUICK_MOVE, player);
                    helper.assertValueEqual(player.getInventory().countItem(Items.STONE_SLAB), 4, "slabs moved");
                    assertProgress(player, task, 6);
                    succeed(helper, player);
                }),
                test(emptyStructure, "craftcountssmithingresults", (helper, player) -> {
                    CraftTask task = start(player, "craft_smithing", Items.NETHERITE_SWORD, 100);
                    AbstractContainerMenu menu = open(helper, player, Blocks.SMITHING_TABLE);
                    for (ClickType click : List.of(ClickType.PICKUP, ClickType.QUICK_MOVE)) {
                        menu.getSlot(0).set(new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
                        menu.getSlot(1).set(new ItemStack(Items.DIAMOND_SWORD));
                        menu.getSlot(2).set(new ItemStack(Items.NETHERITE_INGOT));
                        menu.clicked(3, 0, click, player);
                    }
                    helper.assertValueEqual(player.getInventory().countItem(Items.NETHERITE_SWORD), 1, "swords moved");
                    assertProgress(player, task, 2);
                    succeed(helper, player);
                }),
                // The anvil's menu is an ItemCombinerMenu like the smithing table's.
                test(emptyStructure, "craftignoresanvilresults", (helper, player) -> {
                    CraftTask task = start(player, "craft_anvil", Items.DIAMOND_SWORD, 100);
                    player.giveExperienceLevels(10);
                    AbstractContainerMenu menu = open(helper, player, Blocks.ANVIL);
                    menu.getSlot(0).set(new ItemStack(Items.DIAMOND_SWORD));
                    player.connection.handleRenameItem(new ServerboundRenameItemPacket("Renamed"));
                    menu.clicked(2, 0, ClickType.QUICK_MOVE, player);
                    helper.assertValueEqual(player.getInventory().countItem(Items.DIAMOND_SWORD), 1, "swords moved");
                    assertProgress(player, task, 0);
                    succeed(helper, player);
                }),
                test(emptyStructure, "craftcountsmoddedresultslots", (helper, player) -> {
                    CraftTask task = start(player, "craft_modded", Items.OAK_PLANKS, 100);
                    ModdedStationMenu menu = new ModdedStationMenu();
                    menu.getSlot(0).set(new ItemStack(Items.OAK_PLANKS, 3));
                    menu.clicked(0, 0, ClickType.PICKUP, player);
                    assertProgress(player, task, 3);
                    succeed(helper, player);
                }),
                // MerchantResultSlot calls ItemStack.onCraftedBy too.
                test(emptyStructure, "craftignorestrades", (helper, player) -> {
                    CraftTask task = start(player, "craft_trade", Items.BREAD, 100);
                    Villager villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, TARGET);
                    MerchantOffer offer =
                            new MerchantOffer(new ItemCost(Items.EMERALD), new ItemStack(Items.BREAD, 2), 10, 1, 0.05F);
                    villager.getOffers().add(offer);
                    interact(player, villager);
                    AbstractContainerMenu menu = player.containerMenu;
                    menu.getSlot(0).set(new ItemStack(Items.EMERALD, 2));
                    menu.clicked(2, 0, ClickType.PICKUP, player);
                    menu.clicked(2, 0, ClickType.QUICK_MOVE, player);
                    helper.assertValueEqual(offer.getUses(), 2, "trades made");
                    assertProgress(player, task, 0);
                    succeed(helper, player);
                }));
    }

    // A modded station's menu whose result slot calls ItemStack.onCraftedBy, as vanilla's stonecutter slot does.
    private static final class ModdedStationMenu extends AbstractContainerMenu {
        ModdedStationMenu() {
            super(null, 0);
            addSlot(new Slot(new SimpleContainer(1), 0, 0, 0) {
                @Override
                public void onTake(Player player, ItemStack stack) {
                    stack.onCraftedBy(player.level(), player, stack.getCount());
                    super.onTake(player, stack);
                }
            });
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }
    }

    private static AbstractContainerMenu open(GameTestHelper helper, ServerPlayer player, Block block) {
        helper.setBlock(TARGET, block);
        useOn(helper, player, TARGET);
        return player.containerMenu;
    }

    // The player stands at the structure's origin, within reach of TARGET. A real client's connection ticks its
    // player every tick, which runs Player.tick; a test player's connection isn't ticked unless the test does it.
    private static TestFunction test(String structure, String name, BiConsumer<GameTestHelper, ServerPlayer> body) {
        return test(structure, BATCH, 200, name, body);
    }

    private static TestFunction test(
            String structure, String batch, int maxTicks, String name, BiConsumer<GameTestHelper, ServerPlayer> body) {
        return new TestFunction(batch, "generictasks." + name, structure, maxTicks, 0L, true, helper -> {
            ServerPlayer player = TestPlayers.join(helper.getLevel().getServer());
            Vec3 origin = helper.absoluteVec(new Vec3(0.5, 0, 0.5));
            player.moveTo(origin.x, origin.y, origin.z, 0, 0);
            // GameTest forces only the structure's chunks, and the tests reach a few blocks past it. Entities in a
            // chunk that isn't forced don't tick. GameTestRunner unforces every chunk after each batch.
            BoundingBox.fromCorners(
                            helper.absolutePos(new BlockPos(-1, -1, -1)), helper.absolutePos(new BlockPos(5, 1, 2)))
                    .intersectingChunks()
                    .forEach(chunk -> helper.getLevel().setChunkForced(chunk.x, chunk.z, true));
            helper.onEachTick(player.connection::tick);
            body.accept(helper, player);
        });
    }

    private static void useOn(GameTestHelper helper, ServerPlayer player, BlockPos relative) {
        BlockPos pos = helper.absolutePos(relative);
        BlockHitResult hit =
                new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
        player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hit, 0));
    }

    private static void interact(ServerPlayer player, Entity entity) {
        player.connection.handleInteract(
                ServerboundInteractPacket.createInteractionPacket(entity, false, InteractionHand.MAIN_HAND));
    }

    private static void useItem(ServerPlayer player) {
        player.connection.handleUseItem(
                new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 0, player.getYRot(), player.getXRot()));
    }

    private static void succeedWhenProgress(GameTestHelper helper, ServerPlayer player, CriterionTask task, int count) {
        helper.succeedWhen(() -> {
            assertProgress(player, task, count);
            TestPlayers.leave(player);
        });
    }

    private static void succeed(GameTestHelper helper, ServerPlayer player) {
        TestPlayers.leave(player);
        helper.succeed();
    }
}
