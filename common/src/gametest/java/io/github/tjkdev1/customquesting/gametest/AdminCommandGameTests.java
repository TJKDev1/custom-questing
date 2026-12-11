package io.github.tjkdev1.customquesting.gametest;

import static io.github.tjkdev1.customquesting.gametest.TestBooks.decode;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.admin.QuestAdminCommand;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestEvents;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.progress.RewardClaims;
import io.github.tjkdev1.customquesting.progress.RewardKey;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

// Each loader registers these through a @GameTestGenerator method and passes its empty structure. The tests subscribe
// to the server's quest events, so they run in a batch of their own. Each runs the commands through a dispatcher of
// its own, with its own book.
public final class AdminCommandGameTests {
    private static final String BATCH = "customquesting_admin";
    private static final ResourceLocation CHAPTER = id("admin");
    private static final ResourceLocation AUTO = id("admin/auto");
    private static final ResourceLocation TASKS = id("admin/tasks");
    private static final ResourceLocation LOCKED = id("admin/locked");

    private AdminCommandGameTests() {}

    public static List<TestFunction> create(String emptyStructure) {
        return List.of(
                test(
                        emptyStructure,
                        "completegivesautorewardsandpublishesevents",
                        AdminCommandGameTests::completeGivesAutoRewardsAndPublishesEvents),
                test(
                        emptyStructure,
                        "resetclearsprogressandmembersclaims",
                        AdminCommandGameTests::resetClearsProgressAndMembersClaims),
                test(
                        emptyStructure,
                        "inspectprintsteamquestandfrontier",
                        AdminCommandGameTests::inspectPrintsTeamQuestAndFrontier),
                test(
                        emptyStructure,
                        "commandsneedadminpermission",
                        AdminCommandGameTests::commandsNeedAdminPermission));
    }

    private static TestFunction test(String emptyStructure, String name, Consumer<GameTestHelper> body) {
        return new TestFunction(BATCH, "admin." + name, emptyStructure, 100, 0L, true, body);
    }

    private static void completeGivesAutoRewardsAndPublishesEvents(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "admin-complete"));
        RewardClaims claims = new RewardClaims(server, () -> index);
        List<String> events = new ArrayList<>();
        QuestEvents.Listener listener = recordEvents(player.getUUID(), events);
        QuestEvents.INSTANCE.subscribe(claims);
        QuestEvents.INSTANCE.subscribe(listener);
        try {
            run(
                    helper,
                    dispatcher(index),
                    admin(player, new ArrayList<>()),
                    "complete player @a[name=admin-complete] " + AUTO);
            helper.assertTrue(
                    QuestStates.of(server, index).isComplete(player.getUUID(), index.indexOf(AUTO)),
                    "Expected the quest complete");
            helper.assertValueEqual(player.getInventory().countItem(Items.DIAMOND), 3, "the auto reward's diamonds");
            helper.assertValueEqual(events, List.of("completed " + AUTO), "the published events");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(listener);
            QuestEvents.INSTANCE.unsubscribe(claims);
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // Completing the quest again after the reset gives its rewards again.
    private static void resetClearsProgressAndMembersClaims(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        RewardClaims claims = new RewardClaims(server, () -> index);
        List<String> events = new ArrayList<>();
        QuestEvents.Listener listener = recordEvents(player.getUUID(), events);
        QuestEvents.INSTANCE.subscribe(claims);
        QuestEvents.INSTANCE.subscribe(listener);
        try {
            CommandDispatcher<CommandSourceStack> dispatcher = dispatcher(index);
            CommandSourceStack source = admin(player, new ArrayList<>());
            QuestStates states = QuestStates.of(server, index);
            states.complete(player.getUUID(), index.indexOf(AUTO));
            states.add(player.getUUID(), player.getUUID(), index.indexOf(TASKS), taskA(index), 1);

            run(helper, dispatcher, source, "reset team " + player.getUUID() + " " + AUTO);
            run(helper, dispatcher, source, "reset team " + player.getUUID() + " " + TASKS);
            helper.assertFalse(states.isComplete(player.getUUID(), index.indexOf(AUTO)), "the quest is complete");
            helper.assertValueEqual(
                    ProgressStore.get(server).team(player.getUUID()).count(TASKS, "a"), 0L, "the task count");
            helper.assertFalse(
                    ProgressStore.get(server).claims(player.getUUID()).isClaimed(new RewardKey(AUTO, "diamonds")),
                    "the reward is still claimed");
            helper.assertValueEqual(
                    events, List.of("completed " + AUTO, "reset " + AUTO, "reset " + TASKS), "the published events");

            run(helper, dispatcher, source, "complete team " + player.getUUID() + " " + AUTO);
            helper.assertValueEqual(player.getInventory().countItem(Items.DIAMOND), 6, "the diamonds after two");
        } finally {
            QuestEvents.INSTANCE.unsubscribe(listener);
            QuestEvents.INSTANCE.unsubscribe(claims);
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    private static Entry<?> taskA(QuestIndex index) {
        return index.quest(index.indexOf(TASKS)).tasks().getFirst();
    }

    // The fresh team's frontier holds AUTO and TASKS; LOCKED waits for AUTO.
    private static void inspectPrintsTeamQuestAndFrontier(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server, new GameProfile(UUID.randomUUID(), "admin-inspect"));
        String team = player.getUUID().toString();
        try {
            CommandDispatcher<CommandSourceStack> dispatcher = dispatcher(index);
            QuestStates.of(server, index)
                    .add(player.getUUID(), player.getUUID(), index.indexOf(TASKS), taskA(index), 1);
            List<Component> output = new ArrayList<>();
            CommandSourceStack source = admin(player, output);

            run(helper, dispatcher, source, "inspect player @a[name=admin-inspect] " + TASKS);
            run(helper, dispatcher, source, "inspect team " + team + " " + LOCKED);
            run(helper, dispatcher, source, "inspect team " + team);
            helper.assertValueEqual(
                    output.stream().map(AdminCommandGameTests::describe).toList(),
                    List.of(
                            "inspect.team [" + team + ", admin-inspect]",
                            "inspect.quest [" + TASKS + ", in_progress]",
                            "inspect.task [a, 1]",
                            "inspect.task [b, 0]",
                            "inspect.team [" + team + ", admin-inspect]",
                            "inspect.quest [" + LOCKED + ", locked]",
                            "inspect.team [" + team + ", admin-inspect]",
                            "inspect.frontier [2]"),
                    "the printed lines");
        } finally {
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    // A player who isn't an op runs the commands as a level 0 source.
    private static void commandsNeedAdminPermission(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestIndex index = index();
        ServerPlayer player = TestPlayers.join(server);
        try {
            CommandDispatcher<CommandSourceStack> dispatcher = dispatcher(index);
            CommandSourceStack source = player.createCommandSourceStack();
            for (String command : List.of(
                    "complete team " + player.getUUID() + " " + AUTO,
                    "reset team " + player.getUUID() + " " + AUTO,
                    "inspect team " + player.getUUID())) {
                try {
                    dispatcher.execute(CustomQuesting.MOD_ID + " " + command, source);
                    helper.fail("A player without customquesting.admin ran " + command);
                } catch (CommandSyntaxException expected) {
                    // A node whose requirement fails is skipped when parsing, so the command is unknown.
                }
            }
            helper.assertFalse(
                    QuestStates.of(server, index).isComplete(player.getUUID(), index.indexOf(AUTO)),
                    "the quest is complete");
        } finally {
            TestPlayers.leave(player);
        }
        helper.succeed();
    }

    private static CommandDispatcher<CommandSourceStack> dispatcher(QuestIndex index) {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        QuestAdminCommand.register(dispatcher, () -> index);
        return dispatcher;
    }

    // What `execute as <player>` from the console gives: a level 2 source for the player. Player targets name the test
    // player, because every test player joins at the same spot and has the same default name.
    private static CommandSourceStack admin(ServerPlayer player, List<Component> output) {
        return player.createCommandSourceStack()
                .withPermission(Commands.LEVEL_GAMEMASTERS)
                .withSource(new CommandSource() {
                    @Override
                    public void sendSystemMessage(Component message) {
                        output.add(message);
                    }

                    @Override
                    public boolean acceptsSuccess() {
                        return true;
                    }

                    @Override
                    public boolean acceptsFailure() {
                        return true;
                    }

                    @Override
                    public boolean shouldInformAdmins() {
                        return false;
                    }
                });
    }

    private static void run(
            GameTestHelper helper,
            CommandDispatcher<CommandSourceStack> dispatcher,
            CommandSourceStack source,
            String command) {
        try {
            dispatcher.execute(CustomQuesting.MOD_ID + " " + command, source);
        } catch (CommandSyntaxException e) {
            helper.fail("Couldn't run " + command + ": " + e.getMessage());
        }
    }

    private static String describe(Component message) {
        TranslatableContents contents = (TranslatableContents) message.getContents();
        return contents.getKey().substring("customquesting.command.".length()) + " "
                + Arrays.toString(contents.getArgs());
    }

    private static QuestEvents.Listener recordEvents(UUID team, List<String> events) {
        return new QuestEvents.Listener() {
            @Override
            public void completed(UUID completer, @Nullable UUID player, ResourceLocation quest) {
                if (completer.equals(team)) {
                    events.add("completed " + quest);
                }
            }

            @Override
            public void reset(UUID resetter, ResourceLocation quest) {
                if (resetter.equals(team)) {
                    events.add("reset " + quest);
                }
            }
        };
    }

    private static QuestIndex index() {
        Codec<Quest> codec = Quest.codec(CustomQuesting.taskTypes(), CustomQuesting.rewardTypes(), false);
        return new QuestIndex(
                TestBooks.books(),
                Map.of(CHAPTER, decode(Chapter.CODEC, "{\"format\": 1, \"title\": \"Admin\"}")),
                Map.of(
                        AUTO,
                        decode(
                                codec,
                                "{\"title\": \"Auto\", \"claim\": \"auto\", \"rewards\": [{\"id\": \"diamonds\","
                                        + " \"type\": \"customquesting:item\", \"item\": {\"id\":"
                                        + " \"minecraft:diamond\"}, \"count\": 3}]}"),
                        TASKS,
                        decode(
                                codec,
                                "{\"title\": \"Tasks\", \"tasks\": [{\"id\": \"a\", \"type\":"
                                        + " \"customquesting:checkmark\"}, {\"id\": \"b\", \"type\":"
                                        + " \"customquesting:checkmark\"}]}"),
                        LOCKED,
                        decode(codec, "{\"title\": \"Locked\", \"dependencies\": [\"" + AUTO + "\"]}")),
                List.of());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "gametest_" + path);
    }
}
