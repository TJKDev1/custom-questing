package io.github.tjkdev1.customquesting.gametest;

import static io.github.tjkdev1.customquesting.gametest.TestBooks.decode;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.progress.CompletionNotices;
import io.github.tjkdev1.customquesting.progress.PlayerClaims;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestEvents;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.progress.RewardClaims;
import io.github.tjkdev1.customquesting.progress.RewardKey;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.task.CheckmarkTask;
import io.github.tjkdev1.customquesting.team.TeamChanges;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.GameType;

// Each loader registers these through a @GameTestGenerator method and passes its empty structure. The tests subscribe
// to the server's quest events, so they run in a batch of their own.
public final class RewardGameTests {
    private static final String BATCH = "customquesting_rewards";
    private static final ResourceLocation CHAPTER = id("rewards");
    private static final ResourceLocation MANUAL = id("rewards/manual");
    private static final ResourceLocation AUTO = id("rewards/auto");
    private static final ResourceLocation FIRST = id("rewards/first");
    private static final ResourceLocation CHECKMARK = id("rewards/checkmark");
    private static final ResourceLocation OVERFLOW = id("rewards/overflow");
    private static final ResourceLocation GAME = id("rewards/game");
    private static final ResourceLocation OPERATOR = id("rewards/operator");
    private static final ResourceLocation MISSING = id("rewards/missing_ids");
    private static final ResourceLocation CHOICE = id("rewards/choice");
    private static final ResourceLocation RANDOM = id("rewards/random");
    private static final ResourceLocation ROOT = ResourceLocation.withDefaultNamespace("story/root");
    private static final String REWARDS = ", \"rewards\": [{\"id\": \"diamonds\", \"type\": \"customquesting:item\","
            + " \"item\": {\"id\": \"minecraft:diamond\"}, \"count\": 3}, {\"id\": \"levels\","
            + " \"type\": \"customquesting:xp\", \"levels\": 5}]";

    private RewardGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(
                test(emptyStructure, "manualclaimgivesrewardsonce", RewardGameTests::manualClaimGivesRewardsOnce),
                test(emptyStructure, "autoclaimgivesonlinemembers", RewardGameTests::autoClaimGivesOnlineMembers),
                test(
                        emptyStructure,
                        "autoclaimwaitsforadeadmembertorespawn",
                        RewardGameTests::autoClaimWaitsForADeadMemberToRespawn),
                test(emptyStructure, "autoclaimgivesonnextlogin", RewardGameTests::autoClaimGivesOnNextLogin),
                test(emptyStructure, "claimsstaywiththeplayer", RewardGameTests::claimsStayWithThePlayer),
                test(
                        emptyStructure,
                        "itemrewardsfilltheinventoryanddroptherest",
                        RewardGameTests::itemRewardsFillTheInventoryAndDropTheRest),
                test(
                        emptyStructure,
                        "loottablecommandadvancementandeffectrewardsaregiven",
                        RewardGameTests::lootTableCommandAdvancementAndEffectRewardsAreGiven),
                test(
                        emptyStructure,
                        "commandrewardscantrunoperatorcommands",
                        RewardGameTests::commandRewardsCantRunOperatorCommands),
                test(
                        emptyStructure,
                        "missingloottablesandadvancementsareskipped",
                        RewardGameTests::missingLootTablesAndAdvancementsAreSkipped),
                test(emptyStructure, "checkmarkclickcompletesthetask", RewardGameTests::checkmarkClickCompletesTheTask),
                test(
                        emptyStructure,
                        "completionnoticereachesonlytheteam",
                        RewardGameTests::completionNoticeReachesOnlyTheTeam),
                test(
                        emptyStructure,
                        "choicerewardwaitsforvalidpicksandgivesthemonce",
                        RewardGameTests::choiceRewardWaitsForValidPicksAndGivesThemOnce),
                test(
                        emptyStructure,
                        "choicepicksafteronethatkillstheplayerwait",
                        RewardGameTests::choicePicksAfterOneThatKillsThePlayerWait),
                test(
                        emptyStructure,
                        "randomrewardgivesonerewardonce",
                        RewardGameTests::randomRewardGivesOneRewardOnce));
    }

    private static TestFunction test(String emptyStructure, String name, Consumer<GameTestHelper> body) {
        return new TestFunction(BATCH, "rewards." + name, emptyStructure, 100, 0L, true, body);
    }

    // A second claim, as from a second payload in the same tick, gives nothing.
    private static void manualClaimGivesRewardsOnce(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        List<RewardKey> claimed = new ArrayList<>();
        QuestEvents.Listener listener = recordClaims(player, claimed);
        QuestEvents.INSTANCE.subscribe(listener);
        try {
            RewardClaims claims = new RewardClaims(server, () -> index);
            claims.claim(player, MANUAL, Map.of());
            assertRewards(helper, player, 0, 0, "before the quest is complete");

            QuestStates.of(server, index).complete(player.getUUID(), index.indexOf(MANUAL));
            assertRewards(helper, player, 0, 0, "before the player claims");
            claims.claim(player, MANUAL, Map.of());
            claims.claim(player, MANUAL, Map.of());
            assertRewards(helper, player, 3, 5, "after two claims");
            helper.assertValueEqual(
                    claimed,
                    List.of(new RewardKey(MANUAL, "diamonds"), new RewardKey(MANUAL, "levels")),
                    "the claimed events");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(listener);
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    private static void autoClaimGivesOnlineMembers(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        ServerPlayer teammate = TestPlayers.join(server);
        TeamChanges.of(server).joined(teammate.getUUID(), player.getUUID());
        RewardClaims claims = new RewardClaims(server, () -> index);
        QuestEvents.INSTANCE.subscribe(claims);
        try {
            QuestStates.of(server, index).complete(player.getUUID(), index.indexOf(AUTO));
            assertRewards(helper, player, 3, 5, "for the player");
            assertRewards(helper, teammate, 3, 5, "for the teammate");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(claims);
            TestPlayers.leave(player);
            TestPlayers.leave(teammate);
        }
        helper.succeed();
    }

    // The rewards would be lost when the player respawns, so they wait until then.
    private static void autoClaimWaitsForADeadMemberToRespawn(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        player.setGameMode(GameType.SURVIVAL);
        RewardClaims claims = new RewardClaims(server, () -> index);
        QuestEvents.INSTANCE.subscribe(claims);
        ServerPlayer respawned = player;
        try {
            player.kill();
            QuestStates.of(server, index).complete(player.getUUID(), index.indexOf(AUTO));
            helper.assertFalse(
                    ProgressStore.get(server).claims(player.getUUID()).isClaimed(new RewardKey(AUTO, "diamonds")),
                    "the reward was claimed while the player was dead");

            respawned = server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
            claims.claimAuto(respawned);
            assertRewards(helper, respawned, 3, 5, "after respawning");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(claims);
            TestPlayers.leave(respawned);
        }
        helper.succeed();
    }

    // Only auto quests are claimed on login.
    private static void autoClaimGivesOnNextLogin(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        GameProfile profile = new GameProfile(UUID.randomUUID(), "test-player");
        TestPlayers.leave(TestPlayers.join(server, profile));
        QuestStates states = QuestStates.of(server, index);
        states.complete(profile.getId(), index.indexOf(AUTO));
        states.complete(profile.getId(), index.indexOf(MANUAL));

        ServerPlayer player = TestPlayers.join(server, profile);
        try {
            new RewardClaims(server, () -> index).claimAuto(player);
            assertRewards(helper, player, 3, 5, "after logging in");
            helper.assertTrue(
                    ProgressStore.get(server).claims(profile.getId()).isClaimed(new RewardKey(AUTO, "diamonds")),
                    "Expected the auto quest's reward claimed");
            helper.assertFalse(
                    ProgressStore.get(server).claims(profile.getId()).isClaimed(new RewardKey(MANUAL, "diamonds")),
                    "Expected the manual quest's reward to wait for the player");
        } finally {
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // The player claims on their team of one, then joins a team that has completed the same quest and another one.
    private static void claimsStayWithThePlayer(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        UUID team = UUID.randomUUID();
        try {
            QuestStates states = QuestStates.of(server, index);
            RewardClaims claims = new RewardClaims(server, () -> index);
            states.complete(player.getUUID(), index.indexOf(MANUAL));
            claims.claim(player, MANUAL, Map.of());
            states.complete(team, index.indexOf(MANUAL));
            states.complete(team, index.indexOf(FIRST));

            TeamChanges.of(server).joined(player.getUUID(), team);
            claims.claim(player, MANUAL, Map.of());
            assertRewards(helper, player, 3, 5, "after claiming a claimed quest on the new team");
            claims.claim(player, FIRST, Map.of());
            assertRewards(helper, player, 6, 10, "after claiming the new team's quest");
        } finally {
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // 70 ender pearls are 5 stacks of 16 or fewer. The inventory has room for 2 of them, and the rest drops at the
    // player's feet.
    private static void itemRewardsFillTheInventoryAndDropTheRest(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        List<ItemEntity> dropped = List.of();
        try {
            // In creative, the inventory takes everything and voids what doesn't fit.
            player.setGameMode(GameType.SURVIVAL);
            Inventory inventory = player.getInventory();
            for (int slot = 2; slot < inventory.items.size(); slot++) {
                inventory.items.set(slot, new ItemStack(Items.STONE, 64));
            }
            QuestStates.of(server, index).complete(player.getUUID(), index.indexOf(OVERFLOW));
            new RewardClaims(server, () -> index).claim(player, OVERFLOW, Map.of());

            helper.assertValueEqual(inventory.getItem(0).getCount(), 16, "the first stack");
            helper.assertValueEqual(inventory.getItem(1).getCount(), 16, "the second stack");
            helper.assertValueEqual(
                    inventory.getItem(0).get(DataComponents.RARITY), Rarity.EPIC, "the given item's rarity");
            dropped = helper.getLevel()
                    .getEntitiesOfClass(
                            ItemEntity.class,
                            player.getBoundingBox().inflate(1),
                            item -> item.getItem().is(Items.ENDER_PEARL));
            helper.assertValueEqual(
                    dropped.stream().mapToInt(item -> item.getItem().getCount()).sum(), 38, "the dropped pearls");
            helper.assertValueEqual(player.totalExperience, 7, "the experience points");
        } finally {
            dropped.forEach(ItemEntity::discard);
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // minecraft:blocks/dirt drops one dirt when nothing exploded. The command gives nothing unless @s is the player.
    private static void lootTableCommandAdvancementAndEffectRewardsAreGiven(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        try {
            QuestStates.of(server, index).complete(player.getUUID(), index.indexOf(GAME));
            new RewardClaims(server, () -> index).claim(player, GAME, Map.of());

            helper.assertValueEqual(player.getInventory().countItem(Items.DIRT), 1, "the dirt from the loot table");
            helper.assertValueEqual(player.getInventory().countItem(Items.TORCH), 32, "the torches from the command");
            AdvancementHolder root = server.getAdvancements().get(ROOT);
            helper.assertTrue(
                    player.getAdvancements().getOrStartProgress(root).isDone(), "Expected the advancement granted");
            MobEffectInstance haste = player.getEffect(MobEffects.DIG_SPEED);
            helper.assertTrue(haste != null, "Expected haste");
            helper.assertValueEqual(haste.getAmplifier(), 1, "the haste amplifier");
            helper.assertValueEqual(haste.getDuration(), 1200, "the haste duration");
        } finally {
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // /debug start needs permission level 3. Every server registers it, unlike /op, which NeoForge's GameTest server
    // leaves out.
    private static void commandRewardsCantRunOperatorCommands(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        try {
            QuestStates.of(server, index).complete(player.getUUID(), index.indexOf(OPERATOR));
            new RewardClaims(server, () -> index).claim(player, OPERATOR, Map.of());
            helper.assertFalse(server.isTimeProfilerRunning(), "the command reward started the profiler");
        } finally {
            if (server.isTimeProfilerRunning()) {
                server.stopTimeProfiler();
            }
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // The skipped rewards count as claimed, and the reward after them is still given.
    private static void missingLootTablesAndAdvancementsAreSkipped(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        try {
            QuestStates.of(server, index).complete(player.getUUID(), index.indexOf(MISSING));
            new RewardClaims(server, () -> index).claim(player, MISSING, Map.of());
            PlayerClaims claims = ProgressStore.get(server).claims(player.getUUID());
            helper.assertTrue(claims.isClaimed(new RewardKey(MISSING, "loot")), "Expected the loot table claimed");
            helper.assertTrue(
                    claims.isClaimed(new RewardKey(MISSING, "advancement")), "Expected the advancement claimed");
            assertRewards(helper, player, 3, 5, "after the missing ids");
        } finally {
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // The quest is auto, but the choice waits for the player's picks. Picks that are too few, repeat an index, point
    // past the last reward or name another reward give nothing. A second claim, as from a second payload in the same
    // tick, gives nothing, even with other picks.
    private static void choiceRewardWaitsForValidPicksAndGivesThemOnce(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        RewardClaims claims = new RewardClaims(server, () -> index);
        List<RewardKey> claimed = new ArrayList<>();
        QuestEvents.Listener listener = recordClaims(player, claimed);
        QuestEvents.INSTANCE.subscribe(claims);
        QuestEvents.INSTANCE.subscribe(listener);
        try {
            QuestStates.of(server, index).complete(player.getUUID(), index.indexOf(CHOICE));
            claims.claimAuto(player);
            claims.claim(player, CHOICE, Map.of("pick", List.of(0)));
            claims.claim(player, CHOICE, Map.of("pick", List.of(1, 1)));
            claims.claim(player, CHOICE, Map.of("pick", List.of(0, 4)));
            claims.claim(player, CHOICE, Map.of("other", List.of(0, 1)));
            assertRewards(helper, player, 0, 0, "before valid picks");
            helper.assertValueEqual(claimed, List.of(), "the claimed events before valid picks");

            claims.claim(player, CHOICE, Map.of("pick", List.of(1, 0)));
            claims.claim(player, CHOICE, Map.of("pick", List.of(2, 1)));
            assertRewards(helper, player, 3, 5, "after valid picks");
            helper.assertValueEqual(player.getInventory().countItem(Items.EMERALD), 0, "the emeralds");
            helper.assertValueEqual(claimed, List.of(new RewardKey(CHOICE, "pick")), "the claimed events");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(listener);
            QuestEvents.INSTANCE.unsubscribe(claims);
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // The kill pick comes first, so the diamonds wait. After respawning, picks that leave out the given kill pick give
    // nothing, and the same picks give the diamonds.
    private static void choicePicksAfterOneThatKillsThePlayerWait(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        player.setGameMode(GameType.SURVIVAL);
        ServerPlayer respawned = player;
        try {
            QuestStates.of(server, index).complete(player.getUUID(), index.indexOf(CHOICE));
            RewardClaims claims = new RewardClaims(server, () -> index);
            claims.claim(player, CHOICE, Map.of("pick", List.of(3, 0)));
            helper.assertFalse(player.isAlive(), "the player survived the kill pick");
            PlayerClaims recorded = ProgressStore.get(server).claims(player.getUUID());
            helper.assertTrue(recorded.isClaimed(new RewardKey(CHOICE, "kill")), "Expected the kill pick claimed");
            helper.assertFalse(recorded.isClaimed(new RewardKey(CHOICE, "pick")), "the choice was claimed");

            respawned = server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
            claims.claim(respawned, CHOICE, Map.of("pick", List.of(0, 1)));
            assertRewards(helper, respawned, 0, 0, "after picks without the kill pick");
            claims.claim(respawned, CHOICE, Map.of("pick", List.of(0, 3)));
            assertRewards(helper, respawned, 3, 0, "after the same picks");
            helper.assertTrue(recorded.isClaimed(new RewardKey(CHOICE, "pick")), "Expected the choice claimed");
        } finally {
            TestPlayers.leave(respawned);
        }
        helper.succeed();
    }

    private static void randomRewardGivesOneRewardOnce(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        try {
            QuestStates.of(server, index).complete(player.getUUID(), index.indexOf(RANDOM));
            RewardClaims claims = new RewardClaims(server, () -> index);
            claims.claim(player, RANDOM, Map.of());
            claims.claim(player, RANDOM, Map.of());
            int diamonds = player.getInventory().countItem(Items.DIAMOND);
            helper.assertTrue(
                    (diamonds == 3 && player.experienceLevel == 0) || (diamonds == 0 && player.experienceLevel == 5),
                    "Expected the diamonds or the levels, once, but got " + diamonds + " diamonds and "
                            + player.experienceLevel + " levels");
        } finally {
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // Clicks that name another task, a quest off the frontier or a missing quest, and a spectator's click, change
    // nothing.
    private static void checkmarkClickCompletesTheTask(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        UUID team = player.getUUID();
        try {
            QuestStates states = QuestStates.of(server, index);
            CheckmarkTask.click(player, index, states, CHECKMARK, "ready");
            helper.assertFalse(states.isComplete(team, index.indexOf(CHECKMARK)), "the locked quest is complete");

            states.complete(team, index.indexOf(FIRST));
            CheckmarkTask.click(player, index, states, CHECKMARK, "other");
            CheckmarkTask.click(player, index, states, id("rewards/missing"), "ready");
            player.setGameMode(GameType.SPECTATOR);
            CheckmarkTask.click(player, index, states, CHECKMARK, "ready");
            helper.assertFalse(
                    states.isComplete(team, index.indexOf(CHECKMARK)), "the quest is complete after wrong clicks");

            player.setGameMode(GameType.SURVIVAL);
            CheckmarkTask.click(player, index, states, CHECKMARK, "ready");
            helper.assertTrue(states.isComplete(team, index.indexOf(CHECKMARK)), "Expected the quest complete");
        } finally {
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    private static QuestEvents.Listener recordClaims(ServerPlayer player, List<RewardKey> claimed) {
        return new QuestEvents.Listener() {
            @Override
            public void claimed(UUID claimer, RewardKey reward) {
                if (claimer.equals(player.getUUID())) {
                    claimed.add(reward);
                }
            }
        };
    }

    private static void assertRewards(
            GameTestHelper helper, ServerPlayer player, int diamonds, int levels, String when) {
        helper.assertValueEqual(player.getInventory().countItem(Items.DIAMOND), diamonds, "the diamonds " + when);
        helper.assertValueEqual(player.experienceLevel, levels, "the levels " + when);
    }

    // The manual quest's rewards wait for a claim, so its notice says they're ready. The auto quest's are given.
    private static void completionNoticeReachesOnlyTheTeam(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        ServerPlayer teammate = TestPlayers.join(server);
        ServerPlayer outsider = TestPlayers.join(server);
        TeamChanges.of(server).joined(teammate.getUUID(), player.getUUID());
        List<String> sent = new ArrayList<>();
        CompletionNotices notices = new CompletionNotices(
                server,
                () -> index,
                (to, notice) -> sent.add(to.getUUID() + " " + notice.quest() + " "
                        + notice.title().getString() + " " + notice.rewardsReady()));
        QuestEvents.INSTANCE.subscribe(notices);
        try {
            QuestStates states = QuestStates.of(server, index);
            states.complete(player.getUUID(), index.indexOf(MANUAL));
            states.complete(player.getUUID(), index.indexOf(AUTO));
            helper.assertValueEqual(
                    sent,
                    List.of(
                            player.getUUID() + " " + MANUAL + " Manual true",
                            teammate.getUUID() + " " + MANUAL + " Manual true",
                            player.getUUID() + " " + AUTO + " Auto false",
                            teammate.getUUID() + " " + AUTO + " Auto false"),
                    "the notices sent");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(notices);
            TestPlayers.leave(player);
            TestPlayers.leave(teammate);
            TestPlayers.leave(outsider);
        }
        helper.succeed();
    }

    private static QuestIndex index() {
        Codec<Quest> codec = Quest.codec(CustomQuesting.taskTypes(), CustomQuesting.rewardTypes(), false);
        return new QuestIndex(
                TestBooks.books(),
                Map.of(CHAPTER, decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Rewards\"}")),
                Map.of(
                        MANUAL, decode(codec, "{\"title\": \"Manual\"" + REWARDS + "}"),
                        AUTO, decode(codec, "{\"title\": \"Auto\", \"claim\": \"auto\"" + REWARDS + "}"),
                        FIRST, decode(codec, "{\"title\": \"First\"" + REWARDS + "}"),
                        OVERFLOW,
                                decode(
                                        codec,
                                        "{\"title\": \"Overflow\", \"rewards\": [{\"id\": \"pearls\","
                                                + " \"type\": \"customquesting:item\", \"item\": {\"id\":"
                                                + " \"minecraft:ender_pearl\", \"components\": {\"minecraft:rarity\":"
                                                + " \"epic\"}}, \"count\": 70}, {\"id\": \"points\","
                                                + " \"type\": \"customquesting:xp\", \"points\": 7}]}"),
                        GAME,
                                decode(
                                        codec,
                                        "{\"title\": \"Game\", \"rewards\": [{\"id\": \"dirt\","
                                                + " \"type\": \"customquesting:loot_table\","
                                                + " \"loot_table\": \"minecraft:blocks/dirt\"}, {\"id\": \"torches\","
                                                + " \"type\": \"customquesting:command\","
                                                + " \"command\": \"give @s minecraft:torch 32\"}, {\"id\": \"root\","
                                                + " \"type\": \"customquesting:advancement\", \"advancement\": \""
                                                + ROOT + "\"}, {\"id\": \"haste\", \"type\": \"customquesting:effect\","
                                                + " \"effect\": \"minecraft:haste\", \"duration\": 1200,"
                                                + " \"amplifier\": 1}]}"),
                        OPERATOR,
                                decode(
                                        codec,
                                        "{\"title\": \"Operator\", \"rewards\": [{\"id\": \"op\","
                                                + " \"type\": \"customquesting:command\", \"command\": \"debug start\"}]}"),
                        MISSING,
                                decode(
                                        codec,
                                        "{\"title\": \"Missing\", \"rewards\": [{\"id\": \"loot\","
                                                + " \"type\": \"customquesting:loot_table\","
                                                + " \"loot_table\": \"customquesting:missing\"}, {\"id\":"
                                                + " \"advancement\", \"type\": \"customquesting:advancement\","
                                                + " \"advancement\": \"customquesting:missing\"}, "
                                                + REWARDS.substring(REWARDS.indexOf('[') + 1)
                                                + "}"),
                        CHOICE,
                                decode(
                                        codec,
                                        "{\"title\": \"Choice\", \"claim\": \"auto\", \"rewards\": [{\"id\": \"pick\","
                                                + " \"type\": \"customquesting:choice\", \"picks\": 2, \"rewards\": "
                                                + REWARDS.substring(REWARDS.indexOf('['), REWARDS.length() - 1)
                                                + ", {\"id\": \"emeralds\", \"type\": \"customquesting:item\","
                                                + " \"item\": {\"id\": \"minecraft:emerald\"}}, {\"id\": \"kill\","
                                                + " \"type\": \"customquesting:command\", \"command\": \"kill @s\"}]}]}"),
                        RANDOM,
                                decode(
                                        codec,
                                        "{\"title\": \"Random\", \"rewards\": [{\"id\": \"roll\","
                                                + " \"type\": \"customquesting:random\", \"rewards\": [{\"reward\": "
                                                + REWARDS.substring(REWARDS.indexOf('{'), REWARDS.indexOf("}, {") + 1)
                                                + "}, {\"reward\": "
                                                + REWARDS.substring(REWARDS.indexOf("}, {") + 3, REWARDS.length() - 1)
                                                + "}]}]}"),
                        CHECKMARK,
                                decode(
                                        codec,
                                        "{\"title\": \"Checkmark\", \"dependencies\": [\"" + FIRST + "\"],"
                                                + " \"tasks\": [{\"id\": \"ready\","
                                                + " \"type\": \"customquesting:checkmark\"}]}")),
                List.of());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest_" + path);
    }
}
